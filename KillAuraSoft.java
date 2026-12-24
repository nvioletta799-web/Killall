package com.example.killaurasoft;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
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
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

public class KillAuraSoft implements ClientModInitializer {
    public static final String MOD_ID = "killaurasoft";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static CombatKillAura killAura;
    public static AutoTotem autoTotem;
    public static PlayerESP playerESP;
    public static AntiBot antiBot;
    public static KeyBinding openGuiKey;

    @Override
    public void onInitializeClient() {
        killAura = new CombatKillAura();
        autoTotem = new AutoTotem();
        playerESP = new PlayerESP();
        antiBot = new AntiBot();

        openGuiKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.killaurasoft.open_gui",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_SHIFT,
                "category.killaurasoft"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openGuiKey.wasPressed()) {
                if (client.currentScreen == null) {
                    client.setScreen(new ClickGuiScreen());
                }
            }
            if (client.player == null || client.world == null) return;

            killAura.tick(client, antiBot);
            autoTotem.tick(client);
        });

        PlayerESP.registerRender();
        LOGGER.info("KillAuraSoft initialized for 1.21.11");
    }

    public static class CombatKillAura {
        private boolean enabled = false;
        private float range = 3.2f;
        private int delayTicks = 0;
        private double chance = 0.4;
        private final Random random = new Random();

        public void toggle() { enabled = !enabled; }
        public void setEnabled(boolean e) { this.enabled = e; }
        public boolean isEnabled() { return enabled; }
        public void setChance(double c) { this.chance = c; }

        public void tick(MinecraftClient client, AntiBot antiBot) {
            if (!enabled || client.player == null || client.world == null) return;
            if (delayTicks > 0) { delayTicks--; return; }

            if (random.nextDouble() > chance) {
                delayTicks = 2 + random.nextInt(4);
                return;
            }

            Entity target = findTarget(client, antiBot);
            if (target == null) return;

            rotateSmoothly(client, target);

            if (client.player.isInAttackRange(target)) {
                client.interactionManager.attackEntity(client.player, target);
                client.player.swingHand(Hand.MAIN_HAND);
                delayTicks = 8 + random.nextInt(7);
            }
        }

        private Entity findTarget(MinecraftClient client, AntiBot antiBot) {
            Entity best = null;
            double bestDist = range;

            for (Entity e : client.world.getEntities()) {
                if (!(e instanceof LivingEntity)) continue;
                if (e == client.player || !e.isAlive()) continue;
                if (!(e instanceof PlayerEntity)) continue;
                if (antiBot.isBot(e)) continue;

                double dist = client.player.distanceTo(e);
                if (dist < bestDist) { bestDist = dist; best = e; }
            }
            return best;
        }

        private void rotateSmoothly(MinecraftClient client, Entity target) {
            double dx = target.getX() - client.player.getX();
            double dy = target.getEyeY() - client.player.getEyeY();
            double dz = target.getZ() - client.player.getZ();
            double dist = Math.sqrt(dx * dx + dz * dz);

            float targetYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
            float targetPitch = (float) -Math.toDegrees(Math.atan2(dy, dist));

            targetYaw += (float) ((random.nextDouble() - 0.5) * 3.0);
            targetPitch += (float) ((random.nextDouble() - 0.5) * 3.0);

            float currentYaw = client.player.getYaw();
            float currentPitch = client.player.getPitch();

            client.player.setYaw(currentYaw + (targetYaw - currentYaw) * 0.35f);
            client.player.setPitch(currentPitch + (targetPitch - currentPitch) * 0.35f);
        }
    }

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

    public static class PlayerESP {
        private boolean enabled = true;
        public void toggle() { enabled = !enabled; }
        public void setEnabled(boolean e) { this.enabled = e; }
        public boolean isEnabled() { return enabled; }

        public static void registerRender() {
            WorldRenderEvents.AFTER_ENTITIES.register(context -> {
                MinecraftClient client = MinecraftClient.getInstance();
                if (!KillAuraSoft.playerESP.isEnabled() || client.player == null || client.world == null) return;

                MatrixStack matrices = context.matrixStack();
                Camera camera = client.gameRenderer.getCamera();
                VertexConsumerProvider consumers = context.consumers();
                if (matrices == null || consumers == null) return;

                for (PlayerEntity player : client.world.getPlayers()) {
                    if (player == client.player) continue;
                    Box box = player.getBoundingBox().expand(0.1);

                    matrices.push();
                    matrices.translate(-camera.getPos().x, -camera.getPos().y, -camera.getPos().z);

                    VertexConsumer buffer = consumers.getBuffer(RenderLayer.getLines());
                    WorldRenderer.drawBox(matrices, buffer, box, 1f, 0f, 0f, 1f);

                    matrices.pop();
                }
            });
        }
    }

    public static class AntiBot {
        private final Set<UUID> bots = new HashSet<>();

        public boolean isBot(Entity entity) {
            if (!(entity instanceof PlayerEntity player)) return false;
            if (player.getUuid().equals(new UUID(0, 0))) return true;
            if (player.getGameProfile().getName().isEmpty()) return true;
            return bots.contains(player.getUuid());
        }
    }

    public static class Module {
        public final String name;
        public final String category;
        public boolean enabled;
        public float chance = 0.4f;

        public Module(String name, String category, boolean enabled) {
            this.name = name;
            this.category = category;
            this.enabled = enabled;
        }

        public void toggle() { enabled = !enabled; }
    }

    public static class ClickGuiScreen extends Screen {
        private final List<Module> modules = new ArrayList<>();
        private int selectedCategory = 0;
        private final String[] categories = {"Combat", "Player", "Render", "Misc"};

        public ClickGuiScreen() {
            super(Text.literal("KillAuraSoft GUI"));
            modules.add(new Module("KillAura", "Combat", false));
            modules.add(new Module("AutoTotem", "Player", true));
            modules.add(new Module("PlayerESP", "Render", true));
            modules.add(new Module("AntiBot", "Misc", true));
        }

        @Override
        public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
            this.renderBackground(ctx);

            int panelX = this.width / 2 - 150;
            int panelY = this.height / 2 - 120;
            int panelW = 300;
            int panelH = 240;

            ctx.fill(panelX, panelY, panelX + panelW, panelY + panelH, 0xDD111111);
            ctx.fill(panelX, panelY, panelX + panelW, panelY + 1, 0xFF55FFFF);
            ctx.fill(panelX, panelY + panelH - 1, panelX + panelW, panelY + panelH, 0xFF55FFFF);
            ctx.fill(panelX, panelY, panelX + 1, panelY + panelH, 0xFF55FFFF);
            ctx.fill(panelX + panelW - 1, panelY, panelX + panelW, panelY + panelH, 0xFF55FFFF);

            ctx.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, panelY + 6, 0xFFFFFF);

            int tabX = panelX + 8;
            for (int i = 0; i < categories.length; i++) {
                int tabW = 68;
                boolean sel = i == selectedCategory;
                ctx.fill(tabX, panelY + 22, tabX + tabW, panelY + 38, sel ? 0xFF2A6F97 : 0xFF222222);
                ctx.drawText(this.textRenderer, categories[i], tabX + 4, panelY + 26, 0xFFFFFF, false);
                tabX += tabW + 4;
            }

            int y = panelY + 46;
            for (Module m : modules) {
                if (!m.category.equals(categories[selectedCategory])) continue;

                int rowX = panelX + 10;
                int rowW = panelW - 20;
                ctx.fill(rowX, y, rowX + rowW, y + 18, m.enabled ? 0xFF1E4620 : 0xFF2A2A2A);
                ctx.drawText(this.textRenderer, m.name, rowX + 4, y + 5, m.enabled ? 0xFF8CFF8C : 0xFFDDDDDD, false);
                ctx.drawText(this.textRenderer, m.enabled ? "ON" : "OFF", rowX + rowW - 24, y + 5, m.enabled ? 0xFF8CFF8C : 0xFFFF6666, false);

                if (m.name.equals("KillAura")) {
                    ctx.drawText(this.textRenderer, String.format("Chance: %.0f%%", m.chance * 100), rowX + 80, y + 5, 0xAAAAAA, false);
                    int sliderX = rowX + 160;
                    int sliderW = 70;
                    ctx.fill(sliderX, y + 7, sliderX + sliderW, y + 11, 0xFF444444);
                    ctx.fill(sliderX, y + 7, sliderX + (int) (sliderW * m.chance), y + 11, 0xFF55FFFF);
                }

                y += 22;
            }

            super.render(ctx, mouseX, mouseY, delta);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            int panelX = this.width / 2 - 150;
            int panelY = this.height / 2 - 120;

            int tabX = panelX + 8;
            for (int i = 0; i < categories.length; i++) {
                int tabW = 68;
                if (mouseX >= tabX && mouseX <= tabX + tabW && mouseY >= panelY + 22 && mouseY <= panelY + 38) {
                    selectedCategory = i;
                    return true;
                }
                tabX += tabW + 4;
            }

            int y = panelY + 46;
            for (Module m : modules) {
                if (!m.category.equals(categories[selectedCategory])) continue;

                int rowX = panelX + 10;
                int rowW = panelW - 20;
                if (mouseX >= rowX && mouseX <= rowX + rowW && mouseY >= y && mouseY <= y + 18) {
                    if (m.name.equals("KillAura") && mouseX >= rowX + 160) {
                        float newChance = (float) ((mouseX - (rowX + 160)) / 70.0);
                        m.chance = Math.max(0f, Math.min(1f, newChance));
                        KillAuraSoft.killAura.setChance(m.chance);
                    } else {
                        m.toggle();
                        switch (m.name) {
                            case "KillAura" -> KillAuraSoft.killAura.setEnabled(m.enabled);
                            case "AutoTotem" -> KillAuraSoft.autoTotem.setEnabled(m.enabled);
                            case "PlayerESP" -> KillAuraSoft.playerESP.setEnabled(m.enabled);
                            default -> {}
                        }
                    }
                    return true;
                }
                y += 22;
            }

            return super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public boolean shouldPause() { return false; }
    }
}