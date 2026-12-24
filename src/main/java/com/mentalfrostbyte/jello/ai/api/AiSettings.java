package com.mentalfrostbyte.jello.ai.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Jello AI's own settings (Settings › Jello AI pages, boards 12 to 14). Every setter saves (the engine installs the
 * saver; {@code jello/ai/settings.json}). Jello Legit overrides some at run time whatever is saved here: human turning,
 * hotbar tools, no parkour (plan 4.2); {@link #effectiveTurning(boolean)} and friends say what really applies.
 * Client thread only.
 */
public final class AiSettings {

    /** Settings › Engine. */
    public enum Engine {
        AUTO, JELLO_AI, BARITONE
    }

    public enum Turning {
        HUMAN, QUICK
    }

    /** What to do when lava shows up ahead. SEAL is the default (board 13). ASK is the board's "Stop": a safety stop that asks. */
    public enum LavaAction {
        SEAL, GO_AROUND, ASK
    }

    public enum HostileAction {
        PAUSE, KEEP_GOING
    }

    /** "When the queue ends" (board 11). */
    public enum QueueEnd {
        STAY, GO_HOME, LOG_OUT
    }

    private Runnable onChange = () -> {
    };

    // Engine
    private Engine engine = Engine.AUTO;
    private boolean preferBaritone = false;

    // Movement
    private boolean breakBlocks = true;
    private boolean placeBlocks = true;
    private boolean parkour = false;
    private int maxDrop = 3;
    private boolean doors = true;
    private boolean swim = true;
    private boolean sprint = true;
    private Turning turning = Turning.HUMAN;

    // Safety
    private int lowHealthHearts = 6;
    private boolean eat = true;
    private int eatBelow = 6;
    private LavaAction lava = LavaAction.SEAL;
    private HostileAction hostiles = HostileAction.KEEP_GOING;
    private boolean goAroundMobs = true;
    private boolean useBoats = true;
    private boolean landWithBucket = true;
    private boolean fightMobs = true;
    private int hostileRange = 5;
    private boolean pauseOnInput = true;
    private boolean pauseOnDamage = true;
    private boolean neverBreakTool = true;
    private int toolFloor = 10;
    private boolean neverMineContainers = true;

    // Mining rules (defaults for new Mine setups)
    private MineRules mineRules = MineRules.DEFAULTS;

    // Look and path
    private boolean showPath = true;
    private boolean showBreakPlace = true;
    private boolean showGoalBeam = true;

    // Queue
    private QueueEnd queueEnd = QueueEnd.STAY;

    // Server answers: host -> true "Allow here" / false "Guide only" (Jello Legit); and Jello mode "Don't ask again"
    private final Map<String, Boolean> serverAnswers = new LinkedHashMap<>();
    private final Map<String, Boolean> rulesAcknowledged = new LinkedHashMap<>();

    /** The engine's saver; called after every change. */
    public void setOnChange(Runnable onChange) {
        this.onChange = Objects.requireNonNull(onChange);
    }

    private void changed() {
        this.onChange.run();
    }

    public Engine engine() {
        return this.engine;
    }

    public void setEngine(Engine engine) {
        this.engine = Objects.requireNonNull(engine);
        this.changed();
    }

    /** In Auto, Baritone does everything it can while its add-on is on. Off by default. */
    public boolean preferBaritone() {
        return this.preferBaritone;
    }

    public void setPreferBaritone(boolean on) {
        this.preferBaritone = on;
        this.changed();
    }

    public boolean breakBlocks() {
        return this.breakBlocks;
    }

    public void setBreakBlocks(boolean on) {
        this.breakBlocks = on;
        this.changed();
    }

    public boolean placeBlocks() {
        return this.placeBlocks;
    }

    public void setPlaceBlocks(boolean on) {
        this.placeBlocks = on;
        this.changed();
    }

    /** Parkour jumps over gaps up to 3; never in Jello Legit. */
    public boolean parkour() {
        return this.parkour;
    }

    public void setParkour(boolean on) {
        this.parkour = on;
        this.changed();
    }

    public boolean effectiveParkour(boolean legit) {
        return this.parkour && !legit;
    }

    /** Highest drop without water to land in, 2 to 5. */
    public int maxDrop() {
        return this.maxDrop;
    }

    public void setMaxDrop(int blocks) {
        this.maxDrop = Math.clamp(blocks, 2, 5);
        this.changed();
    }

    /** Opens doors, gates and trapdoors and closes them behind. */
    public boolean doors() {
        return this.doors;
    }

    public void setDoors(boolean on) {
        this.doors = on;
        this.changed();
    }

    /** Swims when there is no dry way. */
    public boolean swim() {
        return this.swim;
    }

    public void setSwim(boolean on) {
        this.swim = on;
        this.changed();
    }

    /** Sprints when hunger is above 6. */
    public boolean sprint() {
        return this.sprint;
    }

    public void setSprint(boolean on) {
        this.sprint = on;
        this.changed();
    }

    public Turning turning() {
        return this.turning;
    }

    public void setTurning(Turning turning) {
        this.turning = Objects.requireNonNull(turning);
        this.changed();
    }

    /** Jello Legit always turns at a human pace. */
    public Turning effectiveTurning(boolean legit) {
        return legit ? Turning.HUMAN : this.turning;
    }

    /** Safety stop below this many hearts (4, 6 or 8). */
    public int lowHealthHearts() {
        return this.lowHealthHearts;
    }

    public void setLowHealthHearts(int hearts) {
        this.lowHealthHearts = Math.clamp(hearts, 1, 10);
        this.changed();
    }

    public boolean eat() {
        return this.eat;
    }

    public void setEat(boolean on) {
        this.eat = on;
        this.changed();
    }

    public int eatBelow() {
        return this.eatBelow;
    }

    public void setEatBelow(int hunger) {
        this.eatBelow = Math.clamp(hunger, 1, 19);
        this.changed();
    }

    public LavaAction lava() {
        return this.lava;
    }

    public void setLava(LavaAction action) {
        this.lava = Objects.requireNonNull(action);
        this.changed();
    }

    public HostileAction hostiles() {
        return this.hostiles;
    }

    public void setHostiles(HostileAction action) {
        this.hostiles = Objects.requireNonNull(action);
        this.changed();
    }

    public int hostileRange() {
        return this.hostileRange;
    }

    public void setHostileRange(int blocks) {
        this.hostileRange = Math.clamp(blocks, 2, 16);
        this.changed();
    }

    /** Plans leave dangerous mobs room, and change when one comes into the way (CR-B5-AI-MOBS). */
    public boolean goAroundMobs() {
        return this.goAroundMobs;
    }

    /** Drops further than {@link #maxDrop()} with a water bucket carried, poured before landing and scooped up again. */
    public boolean landWithBucket() {
        return this.landWithBucket;
    }

    public void setLandWithBucket(boolean on) {
        this.landWithBucket = on;
        this.changed();
    }

    /** Crosses water in a boat the player carries when that is quicker than swimming (CR-B5-AI-BOATS). */
    public boolean useBoats() {
        return this.useBoats;
    }

    public void setUseBoats(boolean on) {
        this.useBoats = on;
        this.changed();
    }

    public void setGoAroundMobs(boolean on) {
        this.goAroundMobs = on;
        this.changed();
    }

    /**
     * Hits a mob that blocks the way or attacks the player. Never creepers, players, pets or villagers. Off in Jello
     * Legit and where the server bans combat automation, whatever this says (CR-B5-AI-MOBS).
     */
    public boolean fightMobs() {
        return this.fightMobs;
    }

    public void setFightMobs(boolean on) {
        this.fightMobs = on;
        this.changed();
    }

    /** WASD, jump or sneak pauses; N resumes. */
    public boolean pauseOnInput() {
        return this.pauseOnInput;
    }

    public void setPauseOnInput(boolean on) {
        this.pauseOnInput = on;
        this.changed();
    }

    /** Damage pauses (not a fall Jello planned). */
    public boolean pauseOnDamage() {
        return this.pauseOnDamage;
    }

    public void setPauseOnDamage(boolean on) {
        this.pauseOnDamage = on;
        this.changed();
    }

    public boolean neverBreakTool() {
        return this.neverBreakTool;
    }

    public void setNeverBreakTool(boolean on) {
        this.neverBreakTool = on;
        this.changed();
    }

    /** Uses left at which a tool is swapped. */
    public int toolFloor() {
        return this.toolFloor;
    }

    public void setToolFloor(int uses) {
        this.toolFloor = Math.clamp(uses, 1, 100);
        this.changed();
    }

    /** Chests, shulkers, beds, spawners and signs are never broken. */
    public boolean neverMineContainers() {
        return this.neverMineContainers;
    }

    public void setNeverMineContainers(boolean on) {
        this.neverMineContainers = on;
        this.changed();
    }

    /** Defaults for a new Mine setup. */
    public MineRules mineRules() {
        return this.mineRules;
    }

    public void setMineRules(MineRules rules) {
        this.mineRules = Objects.requireNonNull(rules);
        this.changed();
    }

    /** Draw the path in the world while a job runs. */
    public boolean showPath() {
        return this.showPath;
    }

    public void setShowPath(boolean on) {
        this.showPath = on;
        this.changed();
    }

    /** Mark blocks to break (red) and place (green). */
    public boolean showBreakPlace() {
        return this.showBreakPlace;
    }

    public void setShowBreakPlace(boolean on) {
        this.showBreakPlace = on;
        this.changed();
    }

    public boolean showGoalBeam() {
        return this.showGoalBeam;
    }

    public void setShowGoalBeam(boolean on) {
        this.showGoalBeam = on;
        this.changed();
    }

    public QueueEnd queueEnd() {
        return this.queueEnd;
    }

    public void setQueueEnd(QueueEnd end) {
        this.queueEnd = Objects.requireNonNull(end);
        this.changed();
    }

    /** Jello Legit answers per server host: true "Allow here", false "Guide only". Read-only view. */
    public Map<String, Boolean> serverAnswers() {
        return Map.copyOf(this.serverAnswers);
    }

    public void setServerAnswer(String host, boolean allow) {
        this.serverAnswers.put(host, allow);
        this.changed();
    }

    public void forgetServerAnswer(String host) {
        if (this.serverAnswers.remove(host) != null) {
            this.changed();
        }
    }

    /** Jello mode hosts where "Don't ask again" was ticked on the rules warning. Read-only view. */
    public Map<String, Boolean> rulesAcknowledged() {
        return Map.copyOf(this.rulesAcknowledged);
    }

    public void setRulesAcknowledged(String host, boolean dontAskAgain) {
        this.rulesAcknowledged.put(host, dontAskAgain);
        this.changed();
    }

    public void forgetRulesAcknowledged(String host) {
        if (this.rulesAcknowledged.remove(host) != null) {
            this.changed();
        }
    }
}
