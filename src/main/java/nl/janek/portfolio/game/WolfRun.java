package nl.janek.portfolio.game;

import java.util.ArrayList;
import java.util.List;

/**
 * The rules of Wolf Run, the same as in the browser (wolf-run.js). The browser sends when the
 * player jumped instead of a score, and the server plays that run again to learn the score. An
 * invented score therefore has nowhere to go.
 *
 * <p>Only whole numbers and a seeded random generator, so both languages give exactly the same run.
 * A change here needs the same change there; wolf-run.fixtures.json checks both.
 */
final class WolfRun {
  static final int TICKS_PER_SECOND = 60;
  static final int MAX_TICKS = 20 * 60 * TICKS_PER_SECOND;
  private static final int WOLF_X = 3000;
  private static final int BONE_POINTS = 25;
  private static final int START_SPEED = 220;
  private static final int MAX_SPEED = 460;
  private static final int JUMP = 520;
  private static final int HOLDING_GRAVITY = 24;
  private static final int RELEASED_GRAVITY = 60;
  private static final int FALLING_GRAVITY = 30;
  private static final int JUMP_BUFFER = 8;
  private static final int AHEAD = 60_000;
  private static final int BEHIND = 4000;
  private static final int WOLF_LEFT = 500;
  private static final int WOLF_RIGHT = 2000;
  private static final int WOLF_TOP = 1700;

  private record Box(int left, int right, int bottom, int top) {}

  /** Mushrooms, rock, log, stump and owl. */
  private static final Box[] OBSTACLES = {
    new Box(200, 1200, 0, 1000),
    new Box(200, 1600, 0, 1100),
    new Box(200, 2400, 0, 1000),
    new Box(200, 1200, 0, 2100),
    new Box(300, 1700, 2900, 4000)
  };

  private record Obstacle(int kind, int x) {}

  private record Bone(int x, int y) {}

  private final List<Obstacle> obstacles = new ArrayList<>();
  private final List<Bone> bones = new ArrayList<>();
  private int random;
  private int buffer;
  private boolean wasHeld;
  private int spawned;
  private int nextX = 40_000;
  private int tick;
  private int distance;
  private int speed = START_SPEED;
  private int y;
  private int velocity;
  private int collected;
  private boolean over;

  private WolfRun(int seed) {
    random = seed == 0 ? 1 : seed;
  }

  /** How a run ended. */
  record Result(int score, int ticks) {}

  /** Plays a recorded run: the ticks at which the jump button went down or up, in order. */
  static Result replay(int seed, List<Integer> toggles) {
    var run = new WolfRun(seed);
    boolean held = false;
    int index = 0;
    while (!run.over) {
      if (index < toggles.size() && toggles.get(index) == run.tick) {
        held = !held;
        index++;
      }
      run.step(held);
    }
    return new Result(run.distance / 1000 + run.collected * BONE_POINTS, run.tick);
  }

  private int next(int bound) {
    random ^= random << 13;
    random ^= random >>> 17;
    random ^= random << 5;
    return Integer.remainderUnsigned(random, bound);
  }

  private void spawn() {
    spawned++;
    int kinds = spawned < 5 ? 3 : spawned < 10 ? 4 : 5;
    obstacles.add(new Obstacle(next(kinds), nextX));
    int gap = speed * (65 + next(60));
    if (next(2) == 0) bones.add(new Bone(nextX + gap / 2, next(2) == 0 ? 600 : 3400));
    nextX += gap;
  }

  private void move(boolean held) {
    if (held && !wasHeld) buffer = JUMP_BUFFER;
    else if (buffer > 0) buffer--;
    wasHeld = held;
    if (y == 0 && velocity == 0 && buffer > 0) {
      velocity = JUMP;
      buffer = 0;
    }
    if (y == 0 && velocity == 0) return;
    y += velocity;
    if (velocity <= 0) velocity -= FALLING_GRAVITY;
    else velocity -= held ? HOLDING_GRAVITY : RELEASED_GRAVITY;
    if (y <= 0) {
      y = 0;
      velocity = 0;
    }
  }

  private void step(boolean held) {
    move(held);
    distance += speed;
    speed = Math.min(MAX_SPEED, START_SPEED + tick / 12);
    while (nextX < distance + AHEAD) spawn();
    obstacles.removeIf(obstacle -> obstacle.x() + BEHIND <= distance);

    int left = distance + WOLF_X + WOLF_LEFT;
    int right = distance + WOLF_X + WOLF_RIGHT;
    int top = y + WOLF_TOP;
    bones.removeIf(
        bone -> {
          if (bone.x() < right && bone.x() + 1000 > left && bone.y() < top && bone.y() + 600 > y) {
            collected++;
            return true;
          }
          return bone.x() + BEHIND <= distance;
        });
    boolean hit =
        obstacles.stream()
            .anyMatch(
                obstacle -> {
                  var box = OBSTACLES[obstacle.kind()];
                  return obstacle.x() + box.left() < right
                      && obstacle.x() + box.right() > left
                      && box.bottom() < top
                      && box.top() > y;
                });
    tick++;
    if (hit || tick >= MAX_TICKS) over = true;
  }
}
