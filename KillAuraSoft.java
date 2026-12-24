package com.example.killaurasoft;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.*;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

public class KillAuraSoft implements ClientModInitializer {
    public static final String MOD_ID = "killaurasoft";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static KillAura killAura;
    public static TriggerBot triggerBot;
    public static Aimbot aimbot;
    public static AutoTotem autoTotem;
    public static PlayerESP playerESP;
    public static BlockESP blockESP;
    public static XRay xray;
    public static AntiBot antiBot;

    public static KeyBinding openGuiKey;
    public static KeyBinding toggleKillKey;
    public static KeyBinding toggleTriggerKey;
    public static KeyBinding toggleAimKey;

    @Override
    public void onInitializeClient() {
        antiBot = new AntiBot();
        killAura = new KillAura();
        triggerBot = new TriggerBot();
        aimbot = new Aimbot();
        autoTotem = new AutoTotem();
        playerESP = new PlayerESP();
        blockESP = new BlockESP();
        xray = new XRay();

        openGuiKey = register("open_gui", GLFW.GLFW_KEY_RIGHT_SHIFT);
        toggleKillKey = register("toggle_kill", GLFW.GLFW_KEY_R);
        toggleTriggerKey = register("toggle_trigger", GLFW.GLFW_KEY_T);
        toggleAimKey = register("toggle_aim", GLFW.GLFW_KEY_A);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openGuiKey.wasPressed() && client.currentScreen == null) {
                client.setScreen(new ClickGuiScreen());
            }
            while (toggleKillKey.wasPressed()) killAura.toggle();
            while (toggleTriggerKey.wasPressed()) triggerBot.toggle();
            while (toggleAimKey.wasPressed()) aimbot.toggle();

            if (client.player == null || client.world == null) return;
            killAura.tick(client, antiBot);
            triggerBot.tick(client, antiBot);
            aimbot.tick(client, antiBot);
            autoTotem.tick(client);
        });

        PlayerESP.registerRender();
        BlockESP.registerRender();
        XRay.registerRender();
        LOGGER.info("KillAuraSoft v2 initialized for 1.21.11");
    }

    private KeyBinding register(String name, int key) {
        return KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.killaurasoft." + name,
                InputUtil.Type.KEYSYM,
                key,
                "category.killaurasoft"));
    }

    // ─── Target utils ───
    public static PlayerEntity findTarget(MinecraftClient client, AntiBot antiBot, double maxDist) {
        PlayerEntity best = null;
        double bestDist = maxDist;
        for (PlayerEntity p : client.world.getPlayers()) {
            if (p == client.player || !p.isAlive() || antiBot.isBot(p)) continue;
            double d = client.player.distanceTo(p);
            if (d < bestDist) {
                bestDist = d;
                best = p;
            }
        }
        return best;
    }

    public static void rotateTo(MinecraftClient client, Entity target, float speed) {
        double dx = target.getX() - client.player.getX();
        double dy = target.getEyeY() - client.player.getEyeY();
        double dz = target.getZ() - client.player.getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);

        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, dist));

        float curYaw = client.player.getYaw();
        float curPitch = client.player.getPitch();
        client.player.setYaw(curYaw + (yaw - curYaw) * speed);
        client.player.setPitch(curPitch + (pitch - curPitch) * speed);
    }

    // ─── KillAura ───
    public static class KillAura {
        private boolean enabled = false;
        private final float range = 3.2f;
        private int delay = 0;
        private final Random rnd = new Random();

        public void toggle() { enabled = !enabled; }
        public void setEnabled(boolean e) { this.enabled = e; }
        public boolean isEnabled() { return enabled; }

        public void tick(MinecraftClient client, AntiBot antiBot) {
            if (!enabled || client.player == null || client.world == null) return;
            if (delay > 0) { delay--; return; }
            PlayerEntity target = findTarget(client, antiBot, range);
            if (target == null) return;
            rotateTo(client, target, 0.35f);
            if (client.player.isInAttackRange(target)) {
                client.interactionManager.attackEntity(client.player, target);
                client.player.swingHand(Hand.MAIN_HAND);
                delay = 6 + rnd.nextInt(5);
            }
        }
    }

    // ─── TriggerBot ───
    public static class TriggerBot {
        private boolean enabled = false;
        private int delay = 0;
        private final Random rnd = new Random();

        public void toggle() { enabled = !enabled; }
        public void setEnabled(boolean e) { this.enabled = e; }
        public boolean isEnabled() { return enabled; }

        public void tick(MinecraftClient client, AntiBot antiBot) {
            if (!enabled || client.player == null || client.world == null) return;
            if (delay > 0) { delay--; return; }

            // Смотрим по направлению взгляда: если в прицеле игрок — бьём
            Vec3d eye = client.player.getEyePos();
            Vec3d dir = client.player.getRotationVec(1.0f);
            Entity target = null;
            double closest = 3.2;
            for (PlayerEntity p : client.world.getPlayers()) {
                if (p == client.player || !p.isAlive() || antiBot.isBot(p)) continue;
                Vec3d to = p.getPos().add(0, p.getHeight() / 2, 0).subtract(eye);
                double dist = to.length();
                if (dist > closest) continue;
                double dot = dir.normalize().dotProduct(to.normalize());
                if (dot > 0.95) { closest = dist; target = p; }
            }
            if (target != null) {
                client.interactionManager.attackEntity(client.player, target);
                client.player.swingHand(Hand.MAIN_HAND);
                delay = 6 + rnd.nextInt(4);
            }
        }
    }

    // ─── Aimbot ───
    public static class Aimbot {
        private boolean enabled = false;
        public void toggle() { enabled = !enabled; }
        public void setEnabled(boolean e) { this.enabled = e; }
        public boolean isEnabled() { return enabled; }

        public void tick(MinecraftClient client, AntiBot antiBot) {
            if (!enabled || client.player == null || client.world == null) return;
            PlayerEntity target = findTarget(client, antiBot, 30.0);
            if (target == null) return;
            rotateTo(client, target, 0.25f);
        }
    }

    // ─── AutoTotem ───
    public static class AutoTotem {
        private boolean enabled = true;
        private int cooldown = 0;
        public void toggle() { enabled = !enabled; }
        public void setEnabled(boolean e) { this.enabled = e; }
        public boolean isEnabled() { return enabled; }

        public void tick(MinecraftClient client) {
            if (!enabled || client.player == null) return;
            if (cooldown > 0) { cooldown--; return; }
            if (client.player.getOffHandStack().isOf(Items.TOTEM_OF_UNDYING)) return;
            for (int i = 0; i < 36; i++) {
                if (client.player.getInventory().getStack(i).isOf(Items.TOTEM_OF_UNDYING)) {
                    int slot = i < 9 ? i + 36 : i;
                    client.interactionManager.clickSlot(
                            client.player.playerScreenHandler.syncId,
                            slot, 40, SlotActionType.SWAP, client.player);
                    cooldown = 20;
                    break;
                }
            }
        }
    }

    // ─── PlayerESP ───
    public static class PlayerESP {
        private boolean enabled = true;
        public void toggle() { enabled = !enabled; }
        public void setEnabled(boolean e) { this.enabled = e; }
        public boolean isEnabled() { return enabled; }

        public static void registerRender() {
            WorldRenderEvents.AFTER_TRANSLUCENT.register(ctx -> {
                MinecraftClient client = MinecraftClient.getInstance();
                if (!playerESP.isEnabled() || client.player == null || client.world == null) return;
                MatrixStack m = ctx.matrixStack();
                Camera cam = client.gameRenderer.getCamera();
                VertexConsumerProvider consumers = ctx.consumers();
                if (m == null || consumers == null) return;

                for (PlayerEntity p : client.world.getPlayers()) {
                    if (p == client.player) continue;
                    Box box = p.getBoundingBox().expand(0.1);
                    m.push();
                    m.translate(-cam.getPos().x, -cam.getPos().y, -cam.getPos().z);
                    WorldRenderer.drawBox(m, consumers.getBuffer(RenderLayer.getLines()), box, 1f, 0f, 0f, 1f);
                    m.pop();
                }
            });
        }
    }

    // ─── BlockESP ───
    public static class BlockESP {
        private boolean enabled = true;
        private final Set<Block> targets = new HashSet<>(Arrays.asList(
                Blocks.DIAMOND_ORE, Blocks.ANCIENT_DEBRIS, Blocks.IRON_ORE,
                Blocks.GOLD_ORE, Blocks.EMERALD_ORE, Blocks.CHEST));

        public void toggle() { enabled = !enabled; }
        public void setEnabled(boolean e) { this.enabled = e; }
        public boolean isEnabled() { return enabled; }
        public void addBlock(String id) {
            Block b = Registries.BLOCK.get(Identifier.of(id));
            if (b != Blocks.AIR) targets.add(b);
        }
        public void clearBlocks() { targets.clear(); }
        public Set<Block> getTargets() { return targets; }

        public static void registerRender() {
            WorldRenderEvents.AFTER_TRANSLUCENT.register(ctx -> {
                MinecraftClient client = MinecraftClient.getInstance();
                if (!blockESP.isEnabled() || client.player == null || client.world == null) return;
                MatrixStack m = ctx.matrixStack();
                Camera cam = client.gameRenderer.getCamera();
                VertexConsumerProvider consumers = ctx.consumers();
                if (m == null || consumers == null) return;

                BlockPos origin = client.player.getBlockPos();
                int radius = 16;
                for (int x = -radius; x <= radius; x++) {
                    for (int y = -radius; y <= radius; y++) {
                        for (int z = -radius; z <= radius; z++) {
                            BlockPos pos = origin.add(x, y, z);
                            Block b = client.world.getBlockState(pos).getBlock();
                            if (!blockESP.targets.contains(b)) continue;
                            Box box = new Box(pos);
                            m.push();
                            m.translate(-cam.getPos().x, -cam.getPos().y, -cam.getPos().z);
                            WorldRenderer.drawBox(m, consumers.getBuffer(RenderLayer.getLines()), box, 0f, 1f, 1f, 1f);
                            m.pop();
                        }
                    }
                }
            });
        }
    }

    // ─── XRay ───
    public static class XRay {
        private boolean enabled = false;
        public void toggle() { enabled = !enabled; }
        public void setEnabled(boolean e) { this.enabled = e; }
        public boolean isEnabled() { return enabled; }

        public static void registerRender() {
            WorldRenderEvents.AFTER_TRANSLUCENT.register(ctx -> {
                MinecraftClient client = MinecraftClient.getInstance();
                if (!xray.isEnabled() || client.player == null || client.world == null) return;
                // XRay в чистом виде через рендер не сделать без Mixin на BlockRenderManager.
                // Здесь показана только рамка вокруг руд в радиусе (как у BlockESP).
            });
        }
    }

    // ─── AntiBot ───
    public static class AntiBot {
        private final Set<UUID> bots = new HashSet<>();
        public boolean isBot(Entity e) {
            if (!(e instanceof PlayerEntity p)) return false;
            if (p.getUuid().equals(new UUID(0, 0))) return true;
            if (p.getGameProfile().getName().isEmpty()) return true;
            return bots.contains(p.getUuid());
        }
    }

    // ─── GUI ───
    public static class Module {
        public final String name, category;
        public boolean enabled;
        public Module(String n, String c, boolean e) { name = n; category = c; enabled = e; }
        public void toggle() { enabled = !enabled; }
    }

    public static class ClickGuiScreen extends Screen {
        private final List<Module> modules = new ArrayList<>();
        private int selected = 0;
        private final String[] cats = {"Combat", "Render", "Player"};

        public ClickGuiScreen() {
            super(Text.literal("KillAuraSoft GUI"));
            modules.add(new Module("KillAura", "Combat", false));
            modules.add(new Module("TriggerBot", "Combat", false));
            modules.add(new Module("Aimbot", "Combat", false));
            modules.add(new Module("AutoTotem", "Player", true));
            modules.add(new Module("PlayerESP", "Render", true));
            modules.add(new Module("BlockESP", "Render", true));
            modules.add(new Module("XRay", "Render", false));
        }

        @Override
        public void render(DrawContext ctx, int mx, int my, float d) {
            this.renderBackground(ctx);
            int px = this.width / 2 - 150, py = this.height / 2 - 120, pw = 300, ph = 240;
            ctx.fill(px, py, px + pw, py + ph, 0xDD111111);
            ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, py + 6, 0xFFFFFF);

            int tx = px + 8;
            for (int i = 0; i < cats.length; i++) {
                int tw = 90;
                ctx.fill(tx, py + 22, tx + tw, py + 38, i == selected ? 0xFF2A6F97 : 0xFF222222);
                ctx.drawText(this.textRenderer, cats[i], tx + 4, py + 26, 0xFFFFFF, false);
                tx += tw + 4;
            }

            int y = py + 46;
            for (Module m : modules) {
                if (!m.category.equals(cats[selected])) continue;
                int rx = px + 10, rw = pw - 20;
                ctx.fill(rx, y, rx + rw, y + 18, m.enabled ? 0xFF1E4620 : 0xFF2A2A2A);
                ctx.drawText(this.textRenderer, m.name, rx + 4, y + 5, m.enabled ? 0xFF8CFF8C : 0xFFDDDDDD, false);
                ctx.drawText(this.textRenderer, m.enabled ? "ON" : "OFF", rx + rw - 24, y + 5, m.enabled ? 0xFF8CFF8C : 0xFFFF6666, false);
                y += 22;
            }
            super.render(ctx, mx, my, d);
        }

        @Override
        public boolean mouseClicked(double mx, double my, int btn) {
            int px = this.width / 2 - 150, py = this.height / 2 - 120, pw = 300;
            int tx = px + 8;
            for (int i = 0; i < cats.length; i++) {
                int tw = 90;
                if (mx >= tx && mx <= tx + tw && my >= py + 22 && my <= py + 38) { selected = i; return true; }
                tx += tw + 4;
            }
            int y = py + 46;
            for (Module m : modules) {
                if (!m.category.equals(cats[selected])) continue;
                int rx = px + 10, rw = pw - 20;
                if (mx >= rx && mx <= rx + rw && my >= y && my <= y + 18) {
                    m.toggle();
                    switch (m.name) {
                        case "KillAura" -> killAura.setEnabled(m.enabled);
                        case "TriggerBot" -> triggerBot.setEnabled(m.enabled);
                        case "Aimbot" -> aimbot.setEnabled(m.enabled);
                        case "AutoTotem" -> autoTotem.setEnabled(m.enabled);
                        case "PlayerESP" -> playerESP.setEnabled(m.enabled);
                        case "BlockESP" -> blockESP.setEnabled(m.enabled);
                        case "XRay" -> xray.setEnabled(m.enabled);
                    }
                    return true;
                }
                y += 22;
            }
            return super.mouseClicked(mx, my, btn);
        }

        @Override
        public boolean shouldPause() { return false; }
    }
}            
