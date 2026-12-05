package nl.janek.portfolio.jobs;

import java.util.UUID;

/** Contains no contact/content data; generation changes on an explicit manual retry. */
public record JobSignal(long id, UUID generation) {
  public JobSignal {
    if (id <= 0 || generation == null) throw new IllegalArgumentException("Invalid job signal");
  }

  public String encode() {
    return id + ":" + generation;
  }

  public static JobSignal decode(String text) {
    if (text == null || !text.matches("[1-9][0-9]{0,18}:[0-9a-fA-F-]{36}"))
      throw new IllegalArgumentException("Invalid job signal");
    var fields = text.split(":", 2);
    return new JobSignal(Long.parseLong(fields[0]), UUID.fromString(fields[1]));
  }
}
