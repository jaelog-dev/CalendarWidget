package dev.jaelog.calendar;

/** The source rejected our credentials (or the session expired); the user has to reconnect. */
public final class AuthRequiredException extends Exception {
  public AuthRequiredException(String message) {
    super(message);
  }
}
