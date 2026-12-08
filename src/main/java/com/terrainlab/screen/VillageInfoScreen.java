package com.terrainlab.screen;

import com.terrainlab.menu.VillageInfoMenu;
import com.terrainlab.village.VillageTier;
import com.terrainlab.village.VillageTierRequirements;
import com.terrainlab.village.VillageInfoSnapshot;
import com.terrainlab.village.VillagerThermalState;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.PageButton;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Village info as an open book, opened from a lectern: the left page holds the summary (population,
 * tier, happiness, trade points and next-tier requirements coloured met/unmet), the right page the
 * villager list, turned with the vanilla page arrows. Both pages are vanilla's book page, the left
 * one mirrored. Trimmed text shows in full as a tooltip.
 */
public class VillageInfoScreen extends AbstractContainerScreen<VillageInfoMenu> {

    private static final Identifier BOOK = Identifier.withDefaultNamespace("textures/gui/book.png");

    // The page in book.png: u 20-166, v 1-181; text sits 16 px in from the bound edge, 114 px wide.
    private static final int PAGE_U = 20;
    private static final int PAGE_V = 1;
    private static final int PAGE_W = 146;
    private static final int PAGE_H = 180;
    private static final int SPINE_OVERLAP = 3;
    private static final int TEXT_INSET = 16;
    private static final int TEXT_WIDTH = 114;

    private static final int BOOK_WIDTH = 2 * (PAGE_W - SPINE_OVERLAP);
    private static final int HEADER_Y = 14;
    private static final int BODY_Y = 30;
    private static final int LINE = 10;
    private static final int VILLAGER_HEIGHT = 20;
    private static final int VILLAGERS_PER_PAGE = 6;
    private static final int ARROW_Y = 156;

    private static final int INK = 0xFF000000;
    private static final int FADED_INK = 0xFF6B5A48;
    private static final int RULE = 0x40000000;
    private static final int MET = 0xFF1E7B1E;
    private static final int UNMET = 0xFFB02020;

    private int page;
    private PageButton forwardButton;
    private PageButton backButton;

    public VillageInfoScreen(VillageInfoMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, villageTitle(menu.getSnapshot()), BOOK_WIDTH, PAGE_H);
        // No inventory slots, so hide the vanilla "Inventory" label.
        this.inventoryLabelY = -1000;
    }

    /**
     * Creates the title using Minecraft's biome-to-villager-type mapping,
     * already resolved and transmitted in the village snapshot.
     */
    private static Component villageTitle(VillageInfoSnapshot.Snapshot snapshot) {
        String type = snapshot.villageType();
        String fallback = switch (type) {
            case "plains" -> "Plains Village";
            case "desert" -> "Desert Village";
            case "savanna" -> "Savanna Village";
            case "snow" -> "Snowy Village";
            case "taiga" -> "Taiga Village";
            case "jungle" -> "Jungle Village";
            case "swamp" -> "Swamp Village";
            default -> null;
        };

        if (fallback == null) {
            return Component.translatableWithFallback("gui.terrainlab.village_info.title", "Village");
        }

        return Component.translatableWithFallback("gui.terrainlab.village_info.title." + type, fallback);
    }

    @Override
    protected void init() {
        super.init();
        this.page = Mth.clamp(this.page, 0, pageCount() - 1);

        int right = rightPageLeft();
        this.backButton = addRenderableWidget(new PageButton(
                right + 43 - PAGE_U, this.topPos + ARROW_Y, false, button -> turnPage(-1), true));
        this.forwardButton = addRenderableWidget(new PageButton(
                right + 116 - PAGE_U, this.topPos + ARROW_Y, true, button -> turnPage(1), true));
        updateButtons();
    }

    private List<VillageInfoSnapshot.Row> rows() {
        return this.menu.getSnapshot().villagers();
    }

    private int pageCount() {
        return Math.max(1, (rows().size() + VILLAGERS_PER_PAGE - 1) / VILLAGERS_PER_PAGE);
    }

    private void turnPage(int step) {
        this.page = Mth.clamp(this.page + step, 0, pageCount() - 1);
        updateButtons();
    }

    private void updateButtons() {
        this.backButton.visible = this.page > 0;
        this.forwardButton.visible = this.page < pageCount() - 1;
    }

    // Layout, in screen coordinates.

    private int spineX() {
        return this.leftPos + BOOK_WIDTH / 2;
    }

    private int rightPageLeft() {
        return spineX() - SPINE_OVERLAP;
    }

    private int leftTextX() {
        return spineX() + SPINE_OVERLAP - TEXT_INSET - TEXT_WIDTH;
    }

    private int rightTextX() {
        return rightPageLeft() + TEXT_INSET;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);

        float u0 = PAGE_U / 256.0F;
        float u1 = (PAGE_U + PAGE_W) / 256.0F;
        float v0 = PAGE_V / 256.0F;
        float v1 = (PAGE_V + PAGE_H) / 256.0F;
        int top = this.topPos;
        int right = rightPageLeft();
        int left = spineX() + SPINE_OVERLAP - PAGE_W;
        // The left page is the same page with its u range reversed, so the binding meets in the middle.
        graphics.blit(BOOK, left, top, left + PAGE_W, top + PAGE_H, u1, u0, v0, v1);
        graphics.blit(BOOK, right, top, right + PAGE_W, top + PAGE_H, u0, u1, v0, v1);

        drawSummaryPage(graphics);
        drawVillagerPage(graphics, mouseX, mouseY);
    }

    private void drawSummaryPage(GuiGraphicsExtractor graphics) {
        VillageInfoSnapshot.Snapshot snapshot = this.menu.getSnapshot();
        int x = leftTextX();
        int y = this.topPos + HEADER_Y;

        String title = fit(this.title.getString(), TEXT_WIDTH);
        text(graphics, title, x + (TEXT_WIDTH - this.font.width(title)) / 2, y, INK);
        rule(graphics, x, y + 11);

        y = this.topPos + BODY_Y;
        text(graphics, "Tier " + snapshot.tier().level() + " (" + tierName(snapshot.tier()) + ")", x, y, INK);
        y += LINE;
        text(graphics, "Villagers: " + snapshot.population(), x, y, INK);
        y += LINE;
        text(graphics, "Happy now: " + percent(snapshot.happiness()), x, y, INK);
        y += LINE;
        if (snapshot.dayAverageHappiness() >= 0.0) {
            text(graphics, "Happy today: " + percent(snapshot.dayAverageHappiness()), x, y, INK);
            y += LINE;
        }
        text(graphics, "Trade points: " + snapshot.tradeQuality(), x, y, INK);
        y += LINE + 6;

        drawNextTier(graphics, snapshot, x, y);
    }

    /**
     * Next-tier requirements, each green when met. These are the promotion thresholds the daily
     * tier check uses.
     */
    private void drawNextTier(GuiGraphicsExtractor graphics, VillageInfoSnapshot.Snapshot snapshot, int x, int y) {
        VillageTier tier = snapshot.tier();
        if (tier == VillageTier.TIER_4_TOWN) {
            text(graphics, "Top tier reached", x, y, MET);
            return;
        }

        VillageTier next = tier.next();
        VillageTierRequirements req = VillageTierRequirements.forTier(next);
        // Promotion is judged on the day's average happiness once one exists.
        double judged = snapshot.dayAverageHappiness() >= 0.0
                ? snapshot.dayAverageHappiness()
                : snapshot.happiness();

        text(graphics, "Next: Tier " + next.level() + " (" + tierName(next) + ")", x, y, FADED_INK);
        y += LINE + 2;
        text(graphics, req.promotionPopulation() + " villagers", x + 6, y, metColor(
                snapshot.population() >= req.promotionPopulation()));
        y += LINE;
        text(graphics, percent(req.promotionHappiness()) + " happy", x + 6, y, metColor(
                judged >= req.promotionHappiness()));
        y += LINE;
        text(graphics, req.promotionTradeQuality() + " trade points", x + 6, y, metColor(
                snapshot.tradeQuality() >= req.promotionTradeQuality()));
    }

    private void drawVillagerPage(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int x = rightTextX();
        int y = this.topPos + HEADER_Y;
        text(graphics, "Villagers", x, y, INK);
        if (pageCount() > 1) {
            String indicator = Component.translatable("book.pageIndicator", this.page + 1, pageCount()).getString();
            text(graphics, indicator, x + TEXT_WIDTH - this.font.width(indicator), y, FADED_INK);
        }
        rule(graphics, x, y + 11);

        List<VillageInfoSnapshot.Row> rows = rows();
        if (rows.isEmpty()) {
            text(graphics, "(no villagers found)", x, this.topPos + BODY_Y, FADED_INK);
            return;
        }

        int first = this.page * VILLAGERS_PER_PAGE;
        int end = Math.min(rows.size(), first + VILLAGERS_PER_PAGE);
        for (int i = first; i < end; i++) {
            VillageInfoSnapshot.Row row = rows.get(i);
            int rowY = this.topPos + BODY_Y + (i - first) * VILLAGER_HEIGHT;

            String level = "Lv " + row.level();
            int levelWidth = this.font.width(level);
            String profession = professionName(row.professionKey());
            String shownProfession = fit(profession, TEXT_WIDTH - levelWidth - 6);
            text(graphics, shownProfession, x, rowY, INK);
            text(graphics, level, x + TEXT_WIDTH - levelWidth, rowY, FADED_INK);

            String status = statusText(row);
            String shownStatus = fit(status, TEXT_WIDTH - 6);
            text(graphics, shownStatus, x + 6, rowY + 9, statusColor(row));

            // Full text on hover when a line had to be trimmed.
            if (mouseX >= x && mouseX < x + TEXT_WIDTH) {
                if (mouseY >= rowY && mouseY < rowY + 9 && !shownProfession.equals(profession)) {
                    tooltip(graphics, profession, mouseX, mouseY);
                } else if (mouseY >= rowY + 9 && mouseY < rowY + 18 && !shownStatus.equals(status)) {
                    tooltip(graphics, status, mouseX, mouseY);
                }
            }
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        // Titles are drawn on the pages.
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0.0 && pageCount() > 1) {
            turnPage(scrollY < 0.0 ? 1 : -1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private void text(GuiGraphicsExtractor graphics, String text, int x, int y, int color) {
        graphics.text(this.font, text, x, y, color, false);
    }

    private void tooltip(GuiGraphicsExtractor graphics, String text, int mouseX, int mouseY) {
        graphics.setTooltipForNextFrame(Component.literal(text), mouseX, mouseY);
    }

    private static void rule(GuiGraphicsExtractor graphics, int x, int y) {
        graphics.fill(x, y, x + TEXT_WIDTH, y + 1, RULE);
    }

    /** Trim to a pixel width, adding "..." if anything was cut. */
    private String fit(String text, int width) {
        if (this.font.width(text) <= width) {
            return text;
        }
        return this.font.plainSubstrByWidth(text, Math.max(0, width - this.font.width("..."))) + "...";
    }

    /** "minecraft:weaponsmith" -> "Weaponsmith", "minecraft:none" -> "Unemployed". */
    private static String professionName(String key) {
        if (key == null || key.isEmpty()) {
            return "?";
        }
        String path = key.contains(":") ? key.substring(key.indexOf(':') + 1) : key;
        if (path.equals("none")) {
            return "Unemployed";
        }
        return titleCase(path);
    }

    /** "TIER_2_VILLAGE" -> "Village". */
    private static String tierName(VillageTier tier) {
        String name = tier.name();
        int split = name.indexOf('_', name.indexOf('_') + 1);
        return titleCase(split >= 0 ? name.substring(split + 1) : name);
    }

    private static String titleCase(String snake) {
        StringBuilder sb = new StringBuilder();
        for (String word : snake.toLowerCase(Locale.ROOT).split("_")) {
            if (word.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
        }
        return sb.toString();
    }

    private static int metColor(boolean met) {
        return met ? MET : UNMET;
    }

    private static String percent(double fraction) {
        return Math.round(fraction * 100.0) + "%";
    }

    private static String statusText(VillageInfoSnapshot.Row row) {
        List<String> parts = new ArrayList<>();
        if (row.scared()) {
            parts.add("Scared");
        }
        if (row.injured()) {
            parts.add("Injured");
        }
        if (row.tired()) {
            parts.add("Tired");
        }
        if (row.trapped()) {
            parts.add("Trapped");
        }
        if (row.hungry()) {
            parts.add("Hungry");
        }
        if (row.thermalState() == VillagerThermalState.COLD) {
            parts.add("Cold");
        }
        if (row.thermalState() == VillagerThermalState.HOT) {
            parts.add("Hot");
        }
        return parts.isEmpty() ? "OK" : String.join(", ", parts);
    }

    /** Darker versions of the old panel's colours, readable on the page. */
    private static int statusColor(VillageInfoSnapshot.Row row) {
        if (row.scared()) {
            return 0xFFB01818;
        }
        if (row.injured()) {
            return 0xFF8E1A1A;
        }
        if (row.tired()) {
            return 0xFFA05A00;
        }
        if (row.trapped()) {
            return 0xFF6A2DA8;
        }
        if (row.hungry()) {
            return 0xFF7A5414;
        }
        if (row.thermalState() == VillagerThermalState.COLD) {
            return 0xFF1F5FA8;
        }
        if (row.thermalState() == VillagerThermalState.HOT) {
            return 0xFFB3501C;
        }
        return MET;
    }
}
