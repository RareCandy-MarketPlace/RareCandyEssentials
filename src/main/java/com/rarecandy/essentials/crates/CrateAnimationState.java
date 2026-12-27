package com.rarecandy.essentials.crates;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public final class CrateAnimationState {

    public static final int[] WHEEL_RING_SLOTS = {
            2, 3, 4, 5, 6,
            15, 24, 33, 42,
            41, 40, 39, 38,
            29, 20, 11
    };
    public static final int WHEEL_CENTER_SLOT = 22;
    public static final int CSGO_WINNER_SLOT = 13;
    public static final int WONDER_CENTER_SLOT = 13;
    public static final int QUICK_TOTAL_TICKS = 60;

    public enum CosmicPhase {
        PICK_FOUR,
        REVEAL_OTHERS,
        PICK_FINAL,
        DONE
    }

    private final CrateAnimationType type;
    private final CrateReward winner;
    private final List<CrateReward> pool;
    private final Random rng;

    private int tick = 0;
    private int stepCount = 0;
    private int nextStepTick = 2;
    private int currentWheelIndex = 0;
    private int targetWheelIndex = 0;
    private final List<CrateReward> tape = new ArrayList<>();
    private boolean finished = false;
    private int wonderLockedColumns = 0;

    private CosmicPhase cosmicPhase = CosmicPhase.PICK_FOUR;
    private final List<Integer> cosmicPickedSlots = new ArrayList<>();
    private int cosmicRevealTick = 0;

    public CrateAnimationState(CrateAnimationType type, CrateReward winner, List<CrateReward> pool, Random rng) {
        this.type = type != null ? type : CrateAnimationType.CSGO;
        this.winner = winner;
        this.pool = (pool == null || pool.isEmpty()) ? List.of(winner) : new ArrayList<>(pool);
        this.rng = rng != null ? rng : new Random();
        if (this.type == CrateAnimationType.CSGO) {
            buildCsgoTape();
        } else if (this.type == CrateAnimationType.WHEEL) {
            this.targetWheelIndex = 24 + this.rng.nextInt(WHEEL_RING_SLOTS.length);
        } else if (this.type == CrateAnimationType.INSTANT) {
            this.finished = true;
        }
    }

    private void buildCsgoTape() {
        tape.clear();
        for (int i = 0; i < 40; i++) {
            tape.add(pool.get(rng.nextInt(pool.size())));
        }
        tape.set(30, winner);
    }

    public boolean advanceTick() {
        if (finished) {
            return false;
        }
        tick++;
        return switch (type) {
            case INSTANT -> {
                finished = true;
                yield true;
            }
            case QUICK -> {
                if (tick >= QUICK_TOTAL_TICKS) {
                    finished = true;
                }
                yield true;
            }
            case CSGO -> advanceCsgo();
            case ROULETTE -> advanceRoulette();
            case WHEEL -> advanceWheel();
            case WONDER -> advanceWonder();
            case COSMIC -> advanceCosmic();
        };
    }

    private boolean advanceCsgo() {
        if (tick < nextStepTick) {
            return false;
        }
        stepCount++;
        if (stepCount >= 26) {
            finished = true;
            return true;
        }
        int delay = stepCount < 14 ? 2 : (stepCount < 20 ? 3 : (stepCount < 23 ? 5 : 8));
        nextStepTick = tick + delay;
        return true;
    }

    private boolean advanceRoulette() {
        if (tick < nextStepTick) {
            return false;
        }
        stepCount++;
        if (stepCount >= 22) {
            finished = true;
            return true;
        }
        int delay = stepCount < 12 ? 2 : (stepCount < 17 ? 4 : 7);
        nextStepTick = tick + delay;
        return true;
    }

    private boolean advanceWheel() {
        if (tick < nextStepTick) {
            return false;
        }
        stepCount++;
        currentWheelIndex = stepCount % WHEEL_RING_SLOTS.length;
        if (stepCount >= targetWheelIndex) {
            finished = true;
            return true;
        }
        int remaining = targetWheelIndex - stepCount;
        int delay = remaining > 14 ? 2 : (remaining > 7 ? 3 : (remaining > 3 ? 5 : 8));
        nextStepTick = tick + delay;
        return true;
    }

    private boolean advanceWonder() {
        if (tick < nextStepTick) {
            return false;
        }
        stepCount++;
        if (stepCount >= 6 && stepCount % 4 == 0 && wonderLockedColumns < 4) {
            wonderLockedColumns++;
        }
        if (wonderLockedColumns >= 4 && stepCount >= 22) {
            finished = true;
            return true;
        }
        nextStepTick = tick + 3;
        return true;
    }

    private boolean advanceCosmic() {
        if (cosmicPhase == CosmicPhase.PICK_FOUR && tick >= 200) {
            while (cosmicPickedSlots.size() < 4) {
                int candidate = 10 + (cosmicPickedSlots.size() * 2);
                if (!cosmicPickedSlots.contains(candidate)) {
                    cosmicPickedSlots.add(candidate);
                }
            }
            cosmicPhase = CosmicPhase.REVEAL_OTHERS;
            cosmicRevealTick = tick + 30;
            return true;
        }
        if (cosmicPhase == CosmicPhase.REVEAL_OTHERS && tick >= cosmicRevealTick) {
            cosmicPhase = CosmicPhase.PICK_FINAL;
            return true;
        }
        if (cosmicPhase == CosmicPhase.PICK_FINAL && tick >= 360) {
            cosmicPhase = CosmicPhase.DONE;
            finished = true;
            return true;
        }
        return false;
    }

    public boolean selectCosmicSlot(int slot) {
        if (type != CrateAnimationType.COSMIC || finished) {
            return false;
        }
        if (cosmicPhase == CosmicPhase.PICK_FOUR) {
            if (!cosmicPickedSlots.contains(slot)) {
                cosmicPickedSlots.add(slot);
            }
            if (cosmicPickedSlots.size() >= 4) {
                cosmicPhase = CosmicPhase.REVEAL_OTHERS;
                cosmicRevealTick = tick + 30;
            }
            return true;
        }
        if (cosmicPhase == CosmicPhase.PICK_FINAL && cosmicPickedSlots.contains(slot)) {
            cosmicPhase = CosmicPhase.DONE;
            finished = true;
            return true;
        }
        return false;
    }

    public CrateReward getCsgoItemAtDisplayIndex(int displayIndex) {
        if (finished) {
            if (displayIndex == 4) {
                return winner;
            }
            return pool.get(Math.floorMod(displayIndex, pool.size()));
        }
        int tapeIdx = stepCount + displayIndex;
        if (tapeIdx < 0) {
            tapeIdx = 0;
        }
        if (tapeIdx >= tape.size()) {
            return tape.get(tape.size() - 1);
        }
        return tape.get(tapeIdx);
    }

    public double quickRiseOffset() {
        double progress = Math.min(1.0, tick / (double) QUICK_TOTAL_TICKS);
        return 1.15 + (progress * 1.15);
    }

    public CrateAnimationType type() {
        return type;
    }

    public CrateReward winner() {
        return winner;
    }

    public int tick() {
        return tick;
    }

    public int stepCount() {
        return stepCount;
    }

    public int currentWheelSlot() {
        return WHEEL_RING_SLOTS[currentWheelIndex];
    }

    public int wonderLockedColumns() {
        return wonderLockedColumns;
    }

    public CosmicPhase cosmicPhase() {
        return cosmicPhase;
    }

    public List<Integer> cosmicPickedSlots() {
        return Collections.unmodifiableList(cosmicPickedSlots);
    }

    public boolean isFinished() {
        return finished;
    }

    public void forceFinish() {
        this.finished = true;
        this.cosmicPhase = CosmicPhase.DONE;
    }
}
