package com.mentalfrostbyte.jello.script;

import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.event.impl.player.action.EventStopUseItem;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * One Java class per installed script module: Jello keeps modules by class ({@code ModuleManager.getModuleMap()}), so two
 * scripts can't share one. A script keeps its slot while the game runs. At most {@link #COUNT} script modules. The event
 * bus reads a class's own methods only, so each class declares the handlers ({@link ScriptModule} does the work).
 */
final class ScriptSlots {
    static final int COUNT = 32;

    private ScriptSlots() {
    }

    static ScriptModule create(int slot, ScriptChecker.Program program) {
        return switch (slot) {
            case 0 -> new S0(program);
            case 1 -> new S1(program);
            case 2 -> new S2(program);
            case 3 -> new S3(program);
            case 4 -> new S4(program);
            case 5 -> new S5(program);
            case 6 -> new S6(program);
            case 7 -> new S7(program);
            case 8 -> new S8(program);
            case 9 -> new S9(program);
            case 10 -> new S10(program);
            case 11 -> new S11(program);
            case 12 -> new S12(program);
            case 13 -> new S13(program);
            case 14 -> new S14(program);
            case 15 -> new S15(program);
            case 16 -> new S16(program);
            case 17 -> new S17(program);
            case 18 -> new S18(program);
            case 19 -> new S19(program);
            case 20 -> new S20(program);
            case 21 -> new S21(program);
            case 22 -> new S22(program);
            case 23 -> new S23(program);
            case 24 -> new S24(program);
            case 25 -> new S25(program);
            case 26 -> new S26(program);
            case 27 -> new S27(program);
            case 28 -> new S28(program);
            case 29 -> new S29(program);
            case 30 -> new S30(program);
            case 31 -> new S31(program);
            default -> throw new IllegalArgumentException("slot " + slot);
        };
    }

    static final class S0 extends ScriptModule {
        S0(ScriptChecker.Program program) {
            super(program, 0);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S1 extends ScriptModule {
        S1(ScriptChecker.Program program) {
            super(program, 1);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S2 extends ScriptModule {
        S2(ScriptChecker.Program program) {
            super(program, 2);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S3 extends ScriptModule {
        S3(ScriptChecker.Program program) {
            super(program, 3);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S4 extends ScriptModule {
        S4(ScriptChecker.Program program) {
            super(program, 4);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S5 extends ScriptModule {
        S5(ScriptChecker.Program program) {
            super(program, 5);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S6 extends ScriptModule {
        S6(ScriptChecker.Program program) {
            super(program, 6);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S7 extends ScriptModule {
        S7(ScriptChecker.Program program) {
            super(program, 7);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S8 extends ScriptModule {
        S8(ScriptChecker.Program program) {
            super(program, 8);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S9 extends ScriptModule {
        S9(ScriptChecker.Program program) {
            super(program, 9);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S10 extends ScriptModule {
        S10(ScriptChecker.Program program) {
            super(program, 10);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S11 extends ScriptModule {
        S11(ScriptChecker.Program program) {
            super(program, 11);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S12 extends ScriptModule {
        S12(ScriptChecker.Program program) {
            super(program, 12);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S13 extends ScriptModule {
        S13(ScriptChecker.Program program) {
            super(program, 13);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S14 extends ScriptModule {
        S14(ScriptChecker.Program program) {
            super(program, 14);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S15 extends ScriptModule {
        S15(ScriptChecker.Program program) {
            super(program, 15);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S16 extends ScriptModule {
        S16(ScriptChecker.Program program) {
            super(program, 16);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S17 extends ScriptModule {
        S17(ScriptChecker.Program program) {
            super(program, 17);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S18 extends ScriptModule {
        S18(ScriptChecker.Program program) {
            super(program, 18);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S19 extends ScriptModule {
        S19(ScriptChecker.Program program) {
            super(program, 19);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S20 extends ScriptModule {
        S20(ScriptChecker.Program program) {
            super(program, 20);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S21 extends ScriptModule {
        S21(ScriptChecker.Program program) {
            super(program, 21);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S22 extends ScriptModule {
        S22(ScriptChecker.Program program) {
            super(program, 22);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S23 extends ScriptModule {
        S23(ScriptChecker.Program program) {
            super(program, 23);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S24 extends ScriptModule {
        S24(ScriptChecker.Program program) {
            super(program, 24);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S25 extends ScriptModule {
        S25(ScriptChecker.Program program) {
            super(program, 25);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S26 extends ScriptModule {
        S26(ScriptChecker.Program program) {
            super(program, 26);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S27 extends ScriptModule {
        S27(ScriptChecker.Program program) {
            super(program, 27);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S28 extends ScriptModule {
        S28(ScriptChecker.Program program) {
            super(program, 28);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S29 extends ScriptModule {
        S29(ScriptChecker.Program program) {
            super(program, 29);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S30 extends ScriptModule {
        S30(ScriptChecker.Program program) {
            super(program, 30);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }

    static final class S31 extends ScriptModule {
        S31(ScriptChecker.Program program) {
            super(program, 31);
        }

        @EventTarget
        public void onUpdate(EventUpdate event) {
            this.update(event);
        }

        @EventTarget
        public void onKey(EventKeyPress event) {
            this.key(event);
        }

        @EventTarget
        public void onStopUseItem(EventStopUseItem event) {
            this.stopUse(event);
        }
    }
}
