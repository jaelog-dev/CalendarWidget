package dev.jaelog.calendar;

import java.io.IOException;
import java.io.StringReader;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/** Read-only CalDAV client (RFC 4791): discovers calendars and reads their events. */
public final class CalDavClient {

  private static final String DAV = "DAV:";
  private static final String CAL = "urn:ietf:params:xml:ns:caldav";
  private static final String APPLE = "http://apple.com/ns/ical/";
  private static final int MULTIGET_BATCH = 50;

  public static final class Collection {
    public final String path;
    public final String name;
    public final String colorHex; // #RRGGBB or ""

    Collection(String path, String name, String colorHex) {
      this.path = path;
      this.name = name;
      this.colorHex = colorHex;
    }
  }

  private final DavHttp http;

  public CalDavClient(DavHttp http) {
    this.http = http;
  }

  public List<Collection> listCalendars() throws Exception {
    String principal = findHref("/.well-known/caldav", DAV, "current-user-principal");
    if (principal == null) principal = findHref("/", DAV, "current-user-principal");
    if (principal == null) throw new IOException("캘린더 계정 정보를 찾지 못했습니다");
    String home = findHref(principal, CAL, "calendar-home-set");
    if (home == null) throw new IOException("캘린더 목록 위치를 찾지 못했습니다");

    Element root = multistatus("PROPFIND", home, 1,
        "<d:propfind xmlns:d='DAV:' xmlns:c='" + CAL + "' xmlns:a='" + APPLE + "'><d:prop>"
            + "<d:resourcetype/><d:displayname/><a:calendar-color/><c:supported-calendar-component-set/>"
            + "</d:prop></d:propfind>");
    List<Collection> out = new ArrayList<>();
    for (Element resp : elements(root, DAV, "response")) {
      Element type = first(resp, DAV, "resourcetype");
      if (type == null || first(type, CAL, "calendar") == null) continue;
      Element comps = first(resp, CAL, "supported-calendar-component-set");
      if (comps != null && !supportsEvents(comps)) continue; // to-do lists
      String path = http.toPath(home, text(resp, DAV, "href"));
      String name = text(resp, DAV, "displayname");
      out.add(new Collection(path, name.isEmpty() ? "캘린더" : name, normalizeColor(text(resp, APPLE, "calendar-color"))));
    }
    return out;
  }

  public List<EventItem> fetchEvents(
      String path, String calendarId, String colorHex, LocalDate from, LocalDate to, ZoneId zone) throws Exception {
    DateTimeFormatter f = DateTimeFormatter.ofPattern("yyyyMMdd", Locale.US);
    // One extra day on both sides so that no time zone falls outside the UTC range.
    String range = "start='" + f.format(from.minusDays(1)) + "T000000Z' end='" + f.format(to.plusDays(2)) + "T000000Z'";
    Element root = multistatus("REPORT", path, 1,
        "<c:calendar-query xmlns:d='DAV:' xmlns:c='" + CAL + "'><d:prop><d:getetag/><c:calendar-data/></d:prop>"
            + "<c:filter><c:comp-filter name='VCALENDAR'><c:comp-filter name='VEVENT'><c:time-range " + range + "/>"
            + "</c:comp-filter></c:comp-filter></c:filter></c:calendar-query>");

    List<EventItem> out = new ArrayList<>();
    List<String> missing = new ArrayList<>();
    collect(root, path, calendarId, colorHex, from, to, zone, out, missing);
    for (int i = 0; i < missing.size(); i += MULTIGET_BATCH) {
      StringBuilder hrefs = new StringBuilder();
      for (String h : missing.subList(i, Math.min(missing.size(), i + MULTIGET_BATCH))) {
        hrefs.append("<d:href>").append(escape(h)).append("</d:href>");
      }
      Element batch = multistatus("REPORT", path, 1,
          "<c:calendar-multiget xmlns:d='DAV:' xmlns:c='" + CAL + "'><d:prop><d:getetag/><c:calendar-data/></d:prop>"
              + hrefs + "</c:calendar-multiget>");
      collect(batch, path, calendarId, colorHex, from, to, zone, out, new ArrayList<String>());
    }
    return out;
  }

  private void collect(
      Element root, String path, String calendarId, String colorHex, LocalDate from, LocalDate to, ZoneId zone,
      List<EventItem> out, List<String> missing) throws IOException {
    for (Element resp : elements(root, DAV, "response")) {
      String ics = text(resp, CAL, "calendar-data");
      if (ics.isEmpty()) {
        String href = text(resp, DAV, "href");
        if (!href.isEmpty() && first(resp, DAV, "propstat") != null) {
          String p = http.toPath(path, href);
          if (!p.endsWith("/")) missing.add(p);
        }
        continue;
      }
      out.addAll(IcsParser.parse(ics, calendarId, colorHex, from, to, zone));
    }
  }

  private String findHref(String path, String ns, String prop) throws Exception {
    String q = "<d:propfind xmlns:d='DAV:' xmlns:x='" + ns + "'><d:prop><x:" + prop + "/></d:prop></d:propfind>";
    DavHttp.Response r = http.request("PROPFIND", path, 0, q);
    if (r.code == 401 || r.code == 403) throw authError();
    if (r.code != 207) return null;
    Element found = first(parse(r.body), ns, prop);
    String href = found == null ? "" : text(found, DAV, "href");
    return href.isEmpty() ? null : http.toPath(path, href);
  }

  private Element multistatus(String method, String path, int depth, String xml) throws Exception {
    DavHttp.Response r = http.request(method, path, depth, xml);
    if (r.code == 401 || r.code == 403) throw authError();
    if (r.code != 207) throw new IOException("서버 응답 " + r.code);
    return parse(r.body);
  }

  private static AuthRequiredException authError() {
    return new AuthRequiredException("아이디 또는 애플리케이션 비밀번호를 확인해 주세요");
  }

  private static Element parse(String xml) throws Exception {
    if (xml.contains("<!DOCTYPE") || xml.contains("<!ENTITY")) throw new IOException("허용되지 않는 응답 형식");
    DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
    dbf.setNamespaceAware(true);
    return dbf.newDocumentBuilder().parse(new InputSource(new StringReader(xml))).getDocumentElement();
  }

  private static boolean supportsEvents(Element comps) {
    List<Element> list = elements(comps, CAL, "comp");
    for (Element c : list) {
      if ("VEVENT".equalsIgnoreCase(c.getAttribute("name"))) return true;
    }
    return list.isEmpty();
  }

  static String normalizeColor(String raw) {
    String c = raw.trim();
    return c.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?") ? c.substring(0, 7).toUpperCase(Locale.US) : "";
  }

  private static String escape(String s) {
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
  }

  private static List<Element> elements(Element parent, String ns, String name) {
    List<Element> out = new ArrayList<>();
    NodeList list = parent.getElementsByTagNameNS(ns, name);
    for (int i = 0; i < list.getLength(); i++) {
      Node n = list.item(i);
      if (n instanceof Element) out.add((Element) n);
    }
    return out;
  }

  private static Element first(Element parent, String ns, String name) {
    List<Element> list = elements(parent, ns, name);
    return list.isEmpty() ? null : list.get(0);
  }

  private static String text(Element parent, String ns, String name) {
    Element e = first(parent, ns, name);
    return e == null || e.getTextContent() == null ? "" : e.getTextContent().trim();
  }
}
