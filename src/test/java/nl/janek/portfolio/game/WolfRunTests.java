package nl.janek.portfolio.game;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class WolfRunTests {
  record Recorded(int seed, List<Integer> toggles, int score, int ticks) {}

  /** The browser's own test writes and checks the same file. */
  @Test
  void replaysEveryRecordedRunLikeTheBrowser() throws Exception {
    var runs =
        JsonMapper.shared()
            .readValue(
                Files.readString(Path.of("frontend/src/wolf-run.fixtures.json")), Recorded[].class);
    assertThat(runs).hasSizeGreaterThanOrEqualTo(18);
    for (var run : runs)
      assertThat(WolfRun.replay(run.seed(), run.toggles()))
          .as("seed %d", run.seed())
          .isEqualTo(new WolfRun.Result(run.score(), run.ticks()));
  }

  @Test
  void aRunEndsAlsoWithNonsenseInput() {
    var result = WolfRun.replay(1, List.of(-5, 900, 3, 3, Integer.MAX_VALUE));
    assertThat(result.ticks()).isBetween(1, WolfRun.MAX_TICKS);
  }
}
