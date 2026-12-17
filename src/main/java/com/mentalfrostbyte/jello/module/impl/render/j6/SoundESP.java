package com.mentalfrostbyte.jello.module.impl.render.j6;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRender3D;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderWorldLabels;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.gui.ui6.world.WorldLabels;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.WorldRender;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.TrueTypeFont;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * SoundESP (render wave, no upstream code): a fading marker where each sound in the world plays, with its name. Footsteps,
 * doors, chests, mobs and explosions all count; sounds without a place (music, the UI) do not.
 * <p>Hook ({@code mixin.j6render.SoundEngineSoundEspMixin}): every sound that starts, through {@code SoundEngine.play},
 * is queued here; the render thread takes the queue. A sound repeating at one spot refreshes its marker.
 * <p>Look follows the other world modules: an α .14 box and a .6 wire that fade over the Duration, drawn through walls,
 * and a NameTags-style label (as LogoutSpots).
 */
public class SoundESP extends Module {
    private static final int MAX_SOUNDS = 128;
    private static final double HALF = 0.25;
    private static final double SAME_SPOT_SQ = 0.5 * 0.5;

    /** The module while it is on, for the mixin. */
    public static volatile @Nullable SoundESP active;

    private final NumberSetting<Float> duration;
    private final NumberSetting<Float> range;
    private final BooleanSetting hideNearby;
    private final BooleanSetting labels;
    private final ColorSetting color;
    private final Queue<Heard> incoming = new ConcurrentLinkedQueue<>();
    private final List<Heard> sounds = new ArrayList<>();

    private record Heard(Vec3 pos, String name, long at) {
    }

    public SoundESP() {
        super(ModuleCategory.RENDER, "SoundESP", "Shows where sounds come from");
        this.registerSetting(this.duration = new NumberSetting<>("Duration", "Seconds a sound stays marked", 3.0F, 1.0F, 10.0F, 0.5F));
        this.registerSetting(this.range = new NumberSetting<>("Range", "Only sounds this close to you", 32.0F, 8.0F, 64.0F, 1.0F));
        this.registerSetting(this.hideNearby = new BooleanSetting("Hide nearby", "Leaves out sounds right next to you, like your own steps", true));
        this.registerSetting(this.labels = new BooleanSetting("Labels", "Names each sound", true));
        this.registerSetting(this.color = new ColorSetting("Color", "The render color", 0xFF3BC8FF));
    }

    @Override
    public void onEnable() {
        this.incoming.clear();
        this.sounds.clear();
        active = this;
    }

    @Override
    public void onDisable() {
        active = null;
        this.incoming.clear();
        this.sounds.clear();
    }

    /** After a config load, which sets the enabled flag without onEnable/onDisable. */
    @Override
    public void initialize() {
        super.initialize();
        active = this.isEnabled() ? this : null;
    }

    @EventTarget
    public void onWorldLoad(EventLoadWorld event) {
        this.incoming.clear();
        this.sounds.clear();
    }

    /** {@code SoundEngine.play}, once the sound has started. */
    public static void heard(SoundInstance sound) {
        SoundESP module = active;
        if (module == null || !module.isEnabled() || sound.isRelative() || sound.getAttenuation() == SoundInstance.Attenuation.NONE) {
            return;
        }

        String name = sound.getIdentifier().getPath().replace('.', ' ').replace('_', ' ');
        module.incoming.add(new Heard(new Vec3(sound.getX(), sound.getY(), sound.getZ()), name, System.currentTimeMillis()));
    }

    /** Takes the queue and drops what is too old, too far or too close (render thread). */
    private void update() {
        long now = System.currentTimeMillis();
        long life = (long) (this.duration.getCurrentValue() * 1000.0F);
        Vec3 me = mc.player == null ? null : mc.player.position();
        double max = this.range.getCurrentValue();
        for (Heard heard; (heard = this.incoming.poll()) != null; ) {
            if (me == null || heard.pos().distanceToSqr(me) > max * max
                    || this.hideNearby.getCurrentValue() && heard.pos().distanceToSqr(mc.player.getEyePosition()) < 4.0) {
                continue;
            }

            Heard sound = heard;
            this.sounds.removeIf(old -> old.name().equals(sound.name()) && old.pos().distanceToSqr(sound.pos()) < SAME_SPOT_SQ);
            this.sounds.add(heard);
        }

        this.sounds.removeIf(heard -> now - heard.at() > life);
        while (this.sounds.size() > MAX_SOUNDS) {
            this.sounds.remove(0);
        }
    }

    @EventTarget
    public void onRender3D(EventRender3D event) {
        this.update();
        if (this.sounds.isEmpty()) {
            return;
        }

        Vec3 cam = WorldRender.cameraPos();
        int base = this.color.getCurrentValue();
        long now = System.currentTimeMillis();
        float life = this.duration.getCurrentValue() * 1000.0F;
        try (Ui6World world = Ui6World.begin()) {
            world.lineWidth(2.0F);
            for (Heard heard : this.sounds) {
                float fade = 1.0F - Math.clamp((now - heard.at()) / life, 0.0F, 1.0F);
                Vec3 at = heard.pos().subtract(cam);
                AABB box = new AABB(at.x - HALF, at.y - HALF, at.z - HALF, at.x + HALF, at.y + HALF, at.z + HALF);
                world.box(box, RenderUtil.applyAlpha(base, 0.14F * fade));
                world.wireBox(box, RenderUtil.applyAlpha(base, 0.6F * fade));
            }
        }
    }

    @EventTarget
    public void onLabels(EventRenderWorldLabels event) {
        if (!this.labels.getCurrentValue()) {
            return;
        }

        for (Heard heard : this.sounds) {
            event.labels.billboard(heard.pos().x, heard.pos().y + 0.6, heard.pos().z, 0.009F, () -> label(heard.name()));
        }
    }

    /** The NameTags panel with the sound's name only, as LogoutSpots draws its names. */
    private static void label(String name) {
        TrueTypeFont font = ResourceRegistry.JelloLightFont25;
        int halfWidth = GuiUx.width(font, name) / 2;
        if (GuiUx.six()) {
            WorldLabels.panel(-halfWidth - 10, -25.0F, halfWidth * 2 + 20, font.getHeight() + 10, WorldLabels.background(), 20.0F);
        } else {
            GuiUx.shadow(-halfWidth - 10, -25.0F, halfWidth * 2 + 20, font.getHeight() + 10, 20.0F, 0.5F);
        }
        GuiUx.text(font, -halfWidth, -20.0F, name, ClientColors.LIGHT_GREYISH_BLUE.getColor());
    }
}
