package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.fly.*;

/**
 * Port of upstream {@code movement/Fly}. Upstream mode order is kept so old configs pick the same mode; "Creative"
 * (abilities flight, Meteor parity) is appended. Vanilla, Creative and Jetpack are P0; VClip and Bow are P1; the
 * server-specific modes are P2 and stay F3's {@code @InDevelopment} stubs until ported.
 */
@InDevelopment
public class Fly extends ModuleWithModuleSettings {
    public Fly() {
        super(
                ModuleCategory.MOVEMENT,
                "Fly",
                "Allows you to fly like a bird",
                new VanillaFly(),
                new VClipFly(),
                new HypixelFly(),
                new MineplexFly(),
                new JetpackFly(),
                new BowFly(),
                new OmegaCraftFly(),
                new ViperMCFly(),
                new VeltPvPFly(),
                new HawkFly(),
                new LibreCraftFly(),
                new ACRFly(),
                new NCPFly(),
                new AGCFly(),
                new HorizonFly(),
                new SpartanFly(),
                new CubecraftFly(),
                new Cubecraft2Fly(),
                new OmegaCraftTestFly(),
                new VerusFly(),
                new CreativeFly()
        );
    }
}
