package net.fabric.hex00.chatkeeper.client.gui;

import net.fabric.hex00.chatkeeper.client.ChatKeeperClient;
import net.fabric.hex00.chatkeeper.client.chat.ChatLogReader;
import net.fabric.hex00.chatkeeper.client.chat.ChatLogReader.CategoryHint;
import net.fabric.hex00.chatkeeper.client.chat.ChatLogReader.FolderNode;
import net.fabric.hex00.chatkeeper.client.chat.ChatLogReader.LogFileEntry;
import net.fabric.hex00.chatkeeper.client.chat.ChatLogReader.OperationResult;
import net.fabric.hex00.chatkeeper.client.chat.ChatLogReader.OperationStatus;
import net.fabric.hex00.chatkeeper.client.chat.FavoritesManager;
import net.fabric.hex00.chatkeeper.client.util.ToastHelper;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.PointerBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

public class LogsScreen extends Screen {

    private static final int TOP_BAR_Y = 26;
    private static final int PANEL_TOP = 52;
    private static final int RIGHT_BOTTOM_OFFSET = 36;
    private static final int LEFT_BOTTOM_OFFSET = 60;
    private static final int LEFT_TOOLS_Y_OFFSET = 54;

    private static final int FOLDER_ROW_HEIGHT = 16;
    private static final int FILE_ROW_HEIGHT = 14;
    private static final int LINE_HEIGHT = 11;
    private static final int RIGHT_HEADER_HEIGHT = 24;
    private static final int MOVE_ROW_HEIGHT = 16;
    private static final int STAR_HITBOX_WIDTH = 13;
    private static final Pattern TIMESTAMP_PREFIX = Pattern.compile("^\\[\\d{2}:\\d{2}:\\d{2}\\] .*");

    @Nullable
    private final Screen parent;

    private FilterMode filterMode = FilterMode.ALL;
    private String searchQuery = "";

    private FolderNode rootNode = ChatLogReader.scanTree();
    private final Set<Path> collapsedFolders = new HashSet<>();
    private final List<LeftRow> leftRows = new ArrayList<>();
    private final List<WrappedMessage> wrappedMessages = new ArrayList<>();

    @Nullable
    private Path selectedTreePath;

    @Nullable
    private LogFileEntry selectedEntry;

    private int leftScroll;
    private int maxLeftScroll;
    private int rightScroll;
    private int maxRightScroll;

    private int leftX;
    private int leftWidth;
    private int leftPanelHeight;
    private int rightX;
    private int rightWidth;
    private int rightPanelHeight;

    private ColoredButton filterAllButton;
    private ColoredButton filterSingleplayerButton;
    private ColoredButton filterMultiplayerButton;
    private ColoredButton filterFavoritesButton;
    private EditBox searchBox;

    private Button newFolderButton;
    private Button renameButton;
    private Button moveButton;

    private Button copyAllButton;
    private Button exportButton;
    private Button openFolderButton;
    private ColoredButton deleteButton;
    private Button backButton;

    private long copiedUntilMs;
    private long deleteConfirmUntilMs;
    private volatile boolean exportInProgress;

    private ModalType activeModal = ModalType.NONE;
    @Nullable
    private Path modalTargetPath;
    private boolean modalTargetIsFile;
    @Nullable
    private Component modalError;

    @Nullable
    private EditBox modalInputBox;
    @Nullable
    private Button modalConfirmButton;
    @Nullable
    private Button modalCancelButton;

    private final List<MoveFolderOption> moveFolderOptions = new ArrayList<>();
    @Nullable
    private Path moveSelectedDir;
    private int moveScroll;
    private int maxMoveScroll;

    private int modalX;
    private int modalY;
    private int modalW;
    private int modalH;
    private int moveListX;
    private int moveListY;
    private int moveListW;
    private int moveListH;

    public LogsScreen(@Nullable Screen parent) {
        super(Component.translatable("gui.chatkeeper.logs.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int margin = 8;
        int gap = 4;

        Component allLabel = Component.translatable("gui.chatkeeper.logs.filter.all");
        Component singleLabel = Component.translatable("gui.chatkeeper.logs.filter.singleplayer");
        Component multiLabel = Component.translatable("gui.chatkeeper.logs.filter.multiplayer");
        Component favLabel = Component.translatable("gui.chatkeeper.logs.filter.favorites");

        int allW = this.font.width(allLabel) + 10;
        int singleW = this.font.width(singleLabel) + 10;
        int multiW = this.font.width(multiLabel) + 10;
        int favW = this.font.width(favLabel) + 10;

        int x = margin;
        this.filterAllButton = this.addRenderableWidget(new ColoredButton(
                x, TOP_BAR_Y, allW, 20, allLabel,
                btn -> this.setFilterMode(FilterMode.ALL)
        ));
        x += allW + gap;

        this.filterSingleplayerButton = this.addRenderableWidget(new ColoredButton(
                x, TOP_BAR_Y, singleW, 20, singleLabel,
                btn -> this.setFilterMode(FilterMode.SINGLEPLAYER)
        ));
        x += singleW + gap;

        this.filterMultiplayerButton = this.addRenderableWidget(new ColoredButton(
                x, TOP_BAR_Y, multiW, 20, multiLabel,
                btn -> this.setFilterMode(FilterMode.MULTIPLAYER)
        ));
        x += multiW + gap;

        this.filterFavoritesButton = this.addRenderableWidget(new ColoredButton(
                x, TOP_BAR_Y, favW, 20, favLabel,
                btn -> this.setFilterMode(FilterMode.FAVORITES)
        ));
        x += favW + 6;

        int searchW = Math.max(60, this.width - margin - x);
        this.searchBox = new EditBox(
                this.font, x, TOP_BAR_Y, searchW, 20,
                Component.translatable("gui.chatkeeper.logs.search_hint")
        );
        this.searchBox.setMaxLength(128);
        this.searchBox.setHint(Component.translatable("gui.chatkeeper.logs.search_hint"));
        this.searchBox.setValue(this.searchQuery);
        this.searchBox.setResponder(value -> {
            if (!this.searchQuery.equals(value)) {
                this.searchQuery = value;
                this.rebuildLeftRows();
                this.rebuildWrappedMessages();
            }
        });
        this.addRenderableWidget(this.searchBox);

        Component newFolderLabel = Component.translatable("gui.chatkeeper.logs.new_folder");
        Component renameLabel = Component.translatable("gui.chatkeeper.logs.rename");
        Component moveLabel = Component.translatable("gui.chatkeeper.logs.move");

        int nfMinW = this.font.width(newFolderLabel) + 8;
        int rnMinW = this.font.width(renameLabel) + 8;
        int mvMinW = this.font.width(moveLabel) + 8;
        int toolGap = 3;
        int minLeftToolsW = nfMinW + rnMinW + mvMinW + toolGap * 2;

        int panelGap = 6;
        int totalPanelWidth = this.width - margin * 2 - panelGap;
        this.leftX = margin;
        this.leftWidth = Math.min(totalPanelWidth / 2, Math.max(minLeftToolsW, (int) (totalPanelWidth * 0.35)));
        this.rightX = this.leftX + this.leftWidth + panelGap;
        this.rightWidth = Math.max(120, this.width - margin - this.rightX);

        this.leftPanelHeight = Math.max(40, this.height - LEFT_BOTTOM_OFFSET - PANEL_TOP);
        this.rightPanelHeight = Math.max(40, this.height - RIGHT_BOTTOM_OFFSET - PANEL_TOP);

        int toolsY = this.height - LEFT_TOOLS_Y_OFFSET;
        int availableToolsW = this.leftWidth - toolGap * 2;
        int nfW = (int) Math.floor((double) availableToolsW * nfMinW / (nfMinW + rnMinW + mvMinW));
        int rnW = (int) Math.floor((double) availableToolsW * rnMinW / (nfMinW + rnMinW + mvMinW));
        int mvW = availableToolsW - nfW - rnW;

        int tx = this.leftX;
        this.newFolderButton = this.addRenderableWidget(
                Button.builder(newFolderLabel, btn -> this.openNewFolderModal())
                        .bounds(tx, toolsY, nfW, 18)
                        .build()
        );
        tx += nfW + toolGap;

        this.renameButton = this.addRenderableWidget(
                Button.builder(renameLabel, btn -> this.openRenameModal())
                        .bounds(tx, toolsY, rnW, 18)
                        .build()
        );
        tx += rnW + toolGap;

        this.moveButton = this.addRenderableWidget(
                Button.builder(moveLabel, btn -> this.openMoveModal())
                        .bounds(tx, toolsY, mvW, 18)
                        .build()
        );

        int bottomY = this.height - 28;
        int bottomGap = 4;

        Component copyAllLabel = Component.translatable("gui.chatkeeper.logs.copy_all");
        Component exportLabel = Component.translatable("gui.chatkeeper.logs.export");
        Component openFolderLabel = Component.translatable("gui.chatkeeper.logs.open_folder");
        Component deleteLabel = Component.translatable("gui.chatkeeper.logs.delete");
        Component backLabel = Component.translatable("gui.chatkeeper.logs.back");

        int copyAllW = this.font.width(copyAllLabel) + 12;
        int exportW = this.font.width(exportLabel) + 12;
        int openFolderW = this.font.width(openFolderLabel) + 12;
        int deleteConfirmW = this.font.width(Component.translatable("gui.chatkeeper.logs.delete_confirm")) + 12;
        int deleteW = Math.max(this.font.width(deleteLabel) + 12, deleteConfirmW);
        int backW = this.font.width(backLabel) + 12;

        int bx = margin;
        this.copyAllButton = this.addRenderableWidget(
                Button.builder(copyAllLabel, btn -> this.onCopyAllPressed())
                        .bounds(bx, bottomY, copyAllW, 20)
                        .build()
        );
        bx += copyAllW + bottomGap;

        this.exportButton = this.addRenderableWidget(
                Button.builder(exportLabel, btn -> this.onExportPressed())
                        .bounds(bx, bottomY, exportW, 20)
                        .build()
        );
        bx += exportW + bottomGap;

        this.openFolderButton = this.addRenderableWidget(
                Button.builder(openFolderLabel, btn -> this.onOpenFolderPressed())
                        .bounds(bx, bottomY, openFolderW, 20)
                        .build()
        );
        bx += openFolderW + bottomGap;

        this.deleteButton = this.addRenderableWidget(new ColoredButton(
                bx, bottomY, deleteW, 20, deleteLabel,
                btn -> this.onDeletePressed()
        ));

        this.backButton = this.addRenderableWidget(
                Button.builder(backLabel, btn -> this.onClose())
                        .bounds(this.width - margin - backW, bottomY, backW, 20)
                        .build()
        );

        this.updateFilterButtonColors();
        this.reloadTreeAndPreserveSelection(this.selectedEntry != null ? this.selectedEntry.path() : null);
        this.updateActionButtonStates();

        if (this.activeModal != ModalType.NONE) {
            this.layoutModalWidgets();
        }
    }

    @Override
    public void onClose() {
        if (this.activeModal != ModalType.NONE) {
            this.closeModal();
            return;
        }
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(guiGraphics, mouseX, mouseY, partialTick);

        guiGraphics.fill(this.leftX, PANEL_TOP, this.leftX + this.leftWidth, PANEL_TOP + this.leftPanelHeight, 0x80000000);
        guiGraphics.renderOutline(this.leftX, PANEL_TOP, this.leftWidth, this.leftPanelHeight, 0xFF444444);

        guiGraphics.fill(this.rightX, PANEL_TOP, this.rightX + this.rightWidth, PANEL_TOP + this.rightPanelHeight, 0x80000000);
        guiGraphics.renderOutline(this.rightX, PANEL_TOP, this.rightWidth, this.rightPanelHeight, 0xFF444444);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.updateDeleteConfirmTimeout();

        boolean modalOpen = this.activeModal != ModalType.NONE;
        int bgMouseX = modalOpen ? -1 : mouseX;
        int bgMouseY = modalOpen ? -1 : mouseY;

        super.render(guiGraphics, bgMouseX, bgMouseY, partialTick);

        guiGraphics.drawCenteredString(this.font, this.title, this.width / 2, 8, 0xFFFFFF);

        this.renderLeftPanel(guiGraphics, bgMouseX, bgMouseY);
        this.renderRightPanel(guiGraphics, bgMouseX, bgMouseY);

        if (modalOpen) {
            this.renderModal(guiGraphics, mouseX, mouseY, partialTick);
        }
    }

    private void renderLeftPanel(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        int x1 = this.leftX + 1;
        int y1 = PANEL_TOP + 1;
        int x2 = this.leftX + this.leftWidth - 1;
        int y2 = PANEL_TOP + this.leftPanelHeight - 1;

        guiGraphics.enableScissor(x1, y1, x2, y2);

        if (this.leftRows.isEmpty()) {
            Component empty = Component.translatable("gui.chatkeeper.logs.empty_list");
            int textX = this.leftX + (this.leftWidth - this.font.width(empty)) / 2;
            int textY = PANEL_TOP + (this.leftPanelHeight - this.font.lineHeight) / 2;
            guiGraphics.drawString(this.font, empty, textX, textY, 0xFF999999, true);
            guiGraphics.disableScissor();
            return;
        }

        int cursorY = PANEL_TOP + 4 - this.leftScroll;
        int rightTextLimit = this.leftX + this.leftWidth - (this.maxLeftScroll > 0 ? 9 : 5);
        FavoritesManager favorites = FavoritesManager.getInstance();

        for (LeftRow row : this.leftRows) {
            int rowH = row.height();
            int rowBottom = cursorY + rowH;

            if (rowBottom >= y1 && cursorY <= y2) {
                boolean hovered = mouseX >= x1 && mouseX < x2
                        && mouseY >= Math.max(y1, cursorY) && mouseY < Math.min(y2, rowBottom);
                boolean selected = this.selectedTreePath != null && this.selectedTreePath.equals(row.path());

                if (selected) {
                    guiGraphics.fill(x1 + 1, cursorY, x2 - 1, rowBottom - 1, 0x5533B5E5);
                    guiGraphics.fill(x1 + 1, cursorY, x1 + 3, rowBottom - 1, 0xFF33B5E5);
                } else if (hovered) {
                    guiGraphics.fill(x1 + 1, cursorY, x2 - 1, rowBottom - 1, 0x22FFFFFF);
                } else if (row instanceof FolderRow) {
                    guiGraphics.fill(x1 + 1, cursorY, x2 - 1, rowBottom - 1, 0x10FFFFFF);
                }

                int indent = row.depth() * 10;
                int drawX = this.leftX + 5 + indent;
                int drawY = cursorY + (rowH - this.font.lineHeight) / 2;

                if (row instanceof FolderRow folderRow) {
                    FolderNode folder = folderRow.node;
                    String arrow = folderRow.collapsed ? "▶" : "▼";
                    guiGraphics.drawString(this.font, arrow, drawX, drawY, 0xFFBBBBBB, true);
                    drawX += this.font.width(arrow) + 3;

                    if (folder.isProtected() && "singleplayer".equalsIgnoreCase(folder.name())) {
                        String tag = "[S]";
                        guiGraphics.drawString(this.font, tag, drawX, drawY, 0xFF55FF55, true);
                        drawX += this.font.width(tag) + 4;
                    } else if (folder.isProtected() && "multiplayer".equalsIgnoreCase(folder.name())) {
                        String tag = "[M]";
                        guiGraphics.drawString(this.font, tag, drawX, drawY, 0xFF55FFFF, true);
                        drawX += this.font.width(tag) + 4;
                    } else {
                        this.drawMiniFolderIcon(guiGraphics, drawX, drawY + 1);
                        drawX += 10;
                    }

                    String suffix = " (" + folderRow.visibleFileCount + ")";
                    int suffixW = this.font.width(suffix);
                    int maxNameW = Math.max(8, rightTextLimit - drawX - suffixW);
                    String nameText = this.truncateToWidth(folder.name(), maxNameW);
                    int nameColor = selected ? 0xFFFFFFFF : (folder.isProtected() ? 0xFFF0F0F0 : 0xFFFFE082);
                    guiGraphics.drawString(this.font, nameText, drawX, drawY, nameColor, true);
                    drawX += this.font.width(nameText);

                    guiGraphics.drawString(this.font, suffix, drawX, drawY, 0xFF999999, true);
                } else if (row instanceof FileRow fileRow) {
                    boolean openedOnRight = this.selectedEntry != null && this.selectedEntry.path().equals(fileRow.entry.path());
                    boolean isFavorite = favorites.isFavorite(fileRow.entry.path());

                    this.drawMiniFileIcon(guiGraphics, drawX + 2, drawY + 1, openedOnRight);
                    drawX += 11;

                    int starZoneLeft = rightTextLimit - STAR_HITBOX_WIDTH;
                    int maxFileW = Math.max(8, starZoneLeft - 2 - drawX);
                    String displayName = this.truncateToWidth(fileRow.entry.fileName(), maxFileW);
                    int color = (selected || openedOnRight) ? 0xFFFFFFFF : 0xFFD8D8D8;
                    guiGraphics.drawString(this.font, displayName, drawX, drawY, color, true);

                    if (isFavorite || hovered || selected || openedOnRight) {
                        String starChar = isFavorite ? "★" : "☆";
                        int starW = this.font.width(starChar);
                        int starDrawX = starZoneLeft + (STAR_HITBOX_WIDTH - starW) / 2;
                        boolean starHovered = hovered && mouseX >= starZoneLeft && mouseX <= rightTextLimit;
                        int starColor = isFavorite ? 0xFFFFD700 : (starHovered ? 0xFFCCCCCC : 0xFF777777);
                        guiGraphics.drawString(this.font, starChar, starDrawX, drawY, starColor, true);
                    }
                }
            }

            cursorY += rowH;
        }

        if (this.maxLeftScroll > 0) {
            this.renderScrollbar(guiGraphics, x2 - 4, y1 + 2, y2 - 2, this.leftScroll, this.maxLeftScroll);
        }

        guiGraphics.disableScissor();
    }

    private void drawMiniFolderIcon(GuiGraphics guiGraphics, int x, int y) {
        guiGraphics.fill(x, y, x + 3, y + 1, 0xFFE5B84B);
        guiGraphics.fill(x, y + 1, x + 7, y + 6, 0xFFD9A326);
        guiGraphics.fill(x + 1, y + 2, x + 6, y + 5, 0xFFF3CA52);
    }

    private void drawMiniFileIcon(GuiGraphics guiGraphics, int x, int y, boolean active) {
        int border = active ? 0xFF81D4FA : 0xFFAAAAAA;
        int fill = active ? 0xFF29B6F6 : 0xFF777777;
        guiGraphics.fill(x, y, x + 5, y + 6, border);
        guiGraphics.fill(x + 1, y + 1, x + 4, y + 5, fill);
    }

    private void renderRightPanel(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        int x1 = this.rightX + 1;
        int y1 = PANEL_TOP + 1;
        int x2 = this.rightX + this.rightWidth - 1;
        int y2 = PANEL_TOP + this.rightPanelHeight - 1;

        guiGraphics.enableScissor(x1, y1, x2, y2);

        if (this.selectedEntry == null) {
            Component hint = Component.translatable("gui.chatkeeper.logs.select_hint");
            int textX = this.rightX + (this.rightWidth - this.font.width(hint)) / 2;
            int textY = PANEL_TOP + (this.rightPanelHeight - this.font.lineHeight) / 2;
            guiGraphics.drawString(this.font, hint, textX, textY, 0xFF999999, true);
            guiGraphics.disableScissor();
            return;
        }

        int headerBottom = PANEL_TOP + RIGHT_HEADER_HEIGHT;
        guiGraphics.fill(x1, y1, x2, headerBottom, 0x35000000);
        guiGraphics.fill(x1, headerBottom - 1, x2, headerBottom, 0xFF444444);

        boolean showCopied = System.currentTimeMillis() < this.copiedUntilMs;
        Component copiedText = Component.translatable("gui.chatkeeper.logs.copied");
        int copiedW = showCopied ? this.font.width(copiedText) + 8 : 0;

        int headerY = PANEL_TOP + (RIGHT_HEADER_HEIGHT - this.font.lineHeight) / 2;
        String tag = switch (this.selectedEntry.categoryHint()) {
            case SINGLEPLAYER -> "[S] ";
            case MULTIPLAYER -> "[M] ";
            default -> "";
        };
        String headerInfo = this.selectedEntry.fileName()
                + "  •  " + tag + this.selectedEntry.sourceName()
                + "  (" + this.selectedEntry.getLines().size() + ")";
        int maxHeaderW = Math.max(20, this.rightWidth - 16 - copiedW);
        String truncatedHeader = this.truncateToWidth(headerInfo, maxHeaderW);
        guiGraphics.drawString(this.font, truncatedHeader, this.rightX + 8, headerY, 0xFFFFFFFF, true);

        if (showCopied) {
            int copiedX = x2 - 6 - this.font.width(copiedText);
            guiGraphics.drawString(this.font, copiedText, copiedX, headerY, 0xFF55FF55, true);
        }

        guiGraphics.disableScissor();

        int contentTop = headerBottom + 1;
        guiGraphics.enableScissor(x1, contentTop, x2, y2);

        int baseY = contentTop + 4 - this.rightScroll;
        int textX = this.rightX + 8;

        for (WrappedMessage msg : this.wrappedMessages) {
            int msgTop = baseY + msg.startOffsetY;
            int msgBottom = baseY + msg.endOffsetY;

            if (msgBottom < contentTop || msgTop > y2) {
                continue;
            }

            boolean hovered = mouseX >= x1 && mouseX < x2 - 6
                    && mouseY >= Math.max(contentTop, msgTop)
                    && mouseY < Math.min(y2, msgBottom);

            if (msg.matchesSearch) {
                guiGraphics.fill(x1 + 2, msgTop, x2 - 6, msgBottom, 0x44FFCC00);
            } else if (hovered) {
                guiGraphics.fill(x1 + 2, msgTop, x2 - 6, msgBottom, 0x20FFFFFF);
            }

            int lineY = msgTop;
            for (FormattedCharSequence seq : msg.lines) {
                if (lineY + LINE_HEIGHT >= contentTop && lineY <= y2) {
                    guiGraphics.drawString(this.font, seq, textX, lineY + 1, 0xFFFFFFFF, true);
                }
                lineY += LINE_HEIGHT;
            }
        }

        if (this.maxRightScroll > 0) {
            this.renderScrollbar(guiGraphics, x2 - 4, contentTop + 2, y2 - 2, this.rightScroll, this.maxRightScroll);
        }

        guiGraphics.disableScissor();
    }

    private void renderModal(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        guiGraphics.flush();
        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(0.0F, 0.0F, 400.0F);

        guiGraphics.fill(0, 0, this.width, this.height, 0xAA000000);

        guiGraphics.fill(this.modalX, this.modalY, this.modalX + this.modalW, this.modalY + this.modalH, 0xF01C1C22);
        guiGraphics.renderOutline(this.modalX, this.modalY, this.modalW, this.modalH, 0xFF666677);

        Component modalTitle = switch (this.activeModal) {
            case NEW_FOLDER -> Component.translatable("gui.chatkeeper.logs.modal.new_folder");
            case RENAME -> Component.translatable("gui.chatkeeper.logs.modal.rename");
            case MOVE -> Component.translatable("gui.chatkeeper.logs.modal.move_to");
            case NONE -> Component.empty();
        };

        guiGraphics.drawCenteredString(this.font, modalTitle, this.modalX + this.modalW / 2, this.modalY + 10, 0xFFFFFF);

        if (this.activeModal == ModalType.MOVE) {
            guiGraphics.fill(
                    this.moveListX,
                    this.moveListY,
                    this.moveListX + this.moveListW,
                    this.moveListY + this.moveListH,
                    0x90000000
            );
            guiGraphics.renderOutline(this.moveListX, this.moveListY, this.moveListW, this.moveListH, 0xFF444455);

            int sx1 = this.moveListX + 1;
            int sy1 = this.moveListY + 1;
            int sx2 = this.moveListX + this.moveListW - 1;
            int sy2 = this.moveListY + this.moveListH - 1;
            guiGraphics.enableScissor(sx1, sy1, sx2, sy2);

            int cursorY = this.moveListY + 3 - this.moveScroll;
            for (MoveFolderOption opt : this.moveFolderOptions) {
                int rowBottom = cursorY + MOVE_ROW_HEIGHT;
                if (rowBottom >= sy1 && cursorY <= sy2) {
                    boolean selected = this.moveSelectedDir != null && this.moveSelectedDir.equals(opt.path);
                    boolean hovered = mouseX >= sx1 && mouseX < sx2
                            && mouseY >= Math.max(sy1, cursorY) && mouseY < Math.min(sy2, rowBottom);

                    if (selected) {
                        guiGraphics.fill(sx1 + 1, cursorY, sx2 - 1, rowBottom - 1, 0x5533B5E5);
                    } else if (hovered) {
                        guiGraphics.fill(sx1 + 1, cursorY, sx2 - 1, rowBottom - 1, 0x22FFFFFF);
                    }

                    int drawX = this.moveListX + 6 + opt.depth * 10;
                    int drawY = cursorY + (MOVE_ROW_HEIGHT - this.font.lineHeight) / 2;
                    this.drawMiniFolderIcon(guiGraphics, drawX, drawY + 1);
                    drawX += 10;

                    int maxW = Math.max(10, (this.moveListX + this.moveListW - 10) - drawX);
                    String label = this.truncateToWidth(opt.displayName, maxW);
                    guiGraphics.drawString(this.font, label, drawX, drawY, selected ? 0xFFFFFFFF : 0xFFDDDDDD, true);
                }
                cursorY += MOVE_ROW_HEIGHT;
            }

            if (this.maxMoveScroll > 0) {
                this.renderScrollbar(guiGraphics, sx2 - 4, sy1 + 2, sy2 - 2, this.moveScroll, this.maxMoveScroll);
            }
            guiGraphics.disableScissor();

            if (this.modalError != null) {
                guiGraphics.drawCenteredString(
                        this.font,
                        this.modalError,
                        this.modalX + this.modalW / 2,
                        this.moveListY + this.moveListH + 4,
                        0xFFFF5555
                );
            }
        }

        guiGraphics.flush();

        if (this.activeModal == ModalType.NEW_FOLDER || this.activeModal == ModalType.RENAME) {
            if (this.modalInputBox != null) {
                this.modalInputBox.setFocused(true);
                this.modalInputBox.render(guiGraphics, mouseX, mouseY, partialTick);
            }
            if (this.modalError != null) {
                guiGraphics.drawCenteredString(
                        this.font,
                        this.modalError,
                        this.modalX + this.modalW / 2,
                        this.modalY + 54,
                        0xFFFF5555
                );
            }
        }

        if (this.modalConfirmButton != null) {
            this.modalConfirmButton.render(guiGraphics, mouseX, mouseY, partialTick);
        }
        if (this.modalCancelButton != null) {
            this.modalCancelButton.render(guiGraphics, mouseX, mouseY, partialTick);
        }

        guiGraphics.flush();
        guiGraphics.pose().popPose();
    }

    private void renderScrollbar(GuiGraphics guiGraphics, int x, int top, int bottom, int scroll, int maxScroll) {
        int trackHeight = bottom - top;
        if (trackHeight <= 8 || maxScroll <= 0) {
            return;
        }
        guiGraphics.fill(x, top, x + 3, bottom, 0x40000000);
        int thumbHeight = Math.max(16, (int) ((float) trackHeight * trackHeight / (trackHeight + maxScroll)));
        int thumbY = top + (int) ((float) (trackHeight - thumbHeight) * scroll / maxScroll);
        guiGraphics.fill(x, thumbY, x + 3, thumbY + thumbHeight, 0xAAFFFFFF);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int delta = (int) (-scrollY * 18.0D);

        if (this.activeModal != ModalType.NONE) {
            if (this.activeModal == ModalType.MOVE && delta != 0
                    && mouseX >= this.moveListX && mouseX < this.moveListX + this.moveListW
                    && mouseY >= this.moveListY && mouseY < this.moveListY + this.moveListH) {
                this.moveScroll = Mth.clamp(this.moveScroll + delta, 0, this.maxMoveScroll);
            }
            return true;
        }

        if (delta == 0) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }

        if (mouseX >= this.leftX && mouseX < this.leftX + this.leftWidth
                && mouseY >= PANEL_TOP && mouseY < PANEL_TOP + this.leftPanelHeight) {
            this.leftScroll = Mth.clamp(this.leftScroll + delta, 0, this.maxLeftScroll);
            return true;
        }
        if (mouseX >= this.rightX && mouseX < this.rightX + this.rightWidth
                && mouseY >= PANEL_TOP && mouseY < PANEL_TOP + this.rightPanelHeight) {
            this.rightScroll = Mth.clamp(this.rightScroll + delta, 0, this.maxRightScroll);
            return true;
        }

        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.activeModal != ModalType.NONE) {
            return this.handleModalMouseClicked(mouseX, mouseY, button);
        }

        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }

        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return false;
        }

        if (mouseX >= this.leftX + 1 && mouseX < this.leftX + this.leftWidth - 1
                && mouseY >= PANEL_TOP + 1 && mouseY < PANEL_TOP + this.leftPanelHeight - 1) {
            int relY = (int) mouseY - (PANEL_TOP + 4) + this.leftScroll;
            int rightTextLimit = this.leftX + this.leftWidth - (this.maxLeftScroll > 0 ? 9 : 5);
            int starZoneLeft = rightTextLimit - STAR_HITBOX_WIDTH;

            int cursor = 0;
            for (LeftRow row : this.leftRows) {
                int next = cursor + row.height();
                if (relY >= cursor && relY < next) {
                    this.resetDeleteConfirm();
                    if (row instanceof FolderRow folderRow) {
                        Path folderPath = folderRow.node.path();
                        boolean wasSelected = folderPath.equals(this.selectedTreePath);
                        int arrowZoneRight = this.leftX + 5 + row.depth() * 10 + 14;
                        this.selectedTreePath = folderPath;
                        if (mouseX <= arrowZoneRight || wasSelected) {
                            if (!this.collapsedFolders.add(folderPath)) {
                                this.collapsedFolders.remove(folderPath);
                            }
                            this.rebuildLeftRows();
                        }
                        this.updateActionButtonStates();
                    } else if (row instanceof FileRow fileRow) {
                        if (mouseX >= starZoneLeft && mouseX <= rightTextLimit) {
                            FavoritesManager.getInstance().toggleFavorite(fileRow.entry.path());
                            this.rebuildLeftRows();
                            this.updateActionButtonStates();
                            return true;
                        }
                        this.selectedTreePath = fileRow.entry.path();
                        if (this.selectedEntry == null || !this.selectedEntry.path().equals(fileRow.entry.path())) {
                            this.selectedEntry = fileRow.entry;
                            this.rightScroll = 0;
                            this.rebuildWrappedMessages();
                        }
                        this.updateActionButtonStates();
                    }
                    return true;
                }
                cursor = next;
            }
            return true;
        }

        int contentTop = PANEL_TOP + RIGHT_HEADER_HEIGHT + 1;
        if (this.selectedEntry != null
                && mouseX >= this.rightX + 1 && mouseX < this.rightX + this.rightWidth - 1
                && mouseY >= contentTop && mouseY < PANEL_TOP + this.rightPanelHeight - 1) {
            int relY = (int) mouseY - (contentTop + 4) + this.rightScroll;
            for (WrappedMessage msg : this.wrappedMessages) {
                if (relY >= msg.startOffsetY && relY < msg.endOffsetY) {
                    if (this.minecraft != null) {
                        this.minecraft.keyboardHandler.setClipboard(msg.rawLine);
                        this.copiedUntilMs = System.currentTimeMillis() + 2000L;
                    }
                    return true;
                }
            }
            return true;
        }

        return false;
    }

    private boolean handleModalMouseClicked(double mouseX, double mouseY, int button) {
        if (this.modalConfirmButton != null && this.modalConfirmButton.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (this.modalCancelButton != null && this.modalCancelButton.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (this.modalInputBox != null && this.modalInputBox.mouseClicked(mouseX, mouseY, button)) {
            this.modalInputBox.setFocused(true);
            return true;
        }

        if (this.activeModal == ModalType.MOVE && button == GLFW.GLFW_MOUSE_BUTTON_LEFT
                && mouseX >= this.moveListX + 1 && mouseX < this.moveListX + this.moveListW - 1
                && mouseY >= this.moveListY + 1 && mouseY < this.moveListY + this.moveListH - 1) {
            int relY = (int) mouseY - (this.moveListY + 3) + this.moveScroll;
            int idx = relY / MOVE_ROW_HEIGHT;
            if (idx >= 0 && idx < this.moveFolderOptions.size()) {
                this.moveSelectedDir = this.moveFolderOptions.get(idx).path;
                this.modalError = null;
            }
            return true;
        }

        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.activeModal != ModalType.NONE) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                this.closeModal();
                return true;
            }
            if ((this.activeModal == ModalType.NEW_FOLDER || this.activeModal == ModalType.RENAME)) {
                if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                    this.submitTextModal();
                    return true;
                }
                if (this.modalInputBox != null) {
                    this.modalInputBox.keyPressed(keyCode, scanCode, modifiers);
                }
            }
            return true;
        }

        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (this.activeModal != ModalType.NONE) {
            if ((this.activeModal == ModalType.NEW_FOLDER || this.activeModal == ModalType.RENAME)
                    && this.modalInputBox != null) {
                this.modalInputBox.charTyped(codePoint, modifiers);
            }
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    private void openNewFolderModal() {
        this.resetDeleteConfirm();
        this.activeModal = ModalType.NEW_FOLDER;
        this.modalTargetPath = this.resolveTargetParentForNewFolder();
        this.modalTargetIsFile = false;
        this.modalError = null;
        this.layoutModalWidgets();
        if (this.modalInputBox != null) {
            this.modalInputBox.setValue("");
            this.modalInputBox.setFocused(true);
        }
    }

    private void openRenameModal() {
        if (this.selectedTreePath == null || ChatLogReader.isProtectedPath(this.selectedTreePath)) {
            return;
        }
        this.resetDeleteConfirm();
        this.activeModal = ModalType.RENAME;
        this.modalTargetPath = this.selectedTreePath;
        this.modalTargetIsFile = Files.isRegularFile(this.selectedTreePath);
        this.modalError = null;
        this.layoutModalWidgets();

        if (this.modalInputBox != null) {
            String currentName = this.selectedTreePath.getFileName().toString();
            if (this.modalTargetIsFile && currentName.toLowerCase(Locale.ROOT).endsWith(".txt")) {
                currentName = currentName.substring(0, currentName.length() - 4);
            }
            this.modalInputBox.setValue(currentName);
            this.modalInputBox.moveCursorToEnd(false);
            this.modalInputBox.setFocused(true);
        }
    }

    private void openMoveModal() {
        if (this.selectedTreePath == null || ChatLogReader.isProtectedPath(this.selectedTreePath)) {
            return;
        }
        this.resetDeleteConfirm();
        this.activeModal = ModalType.MOVE;
        this.modalTargetPath = this.selectedTreePath;
        this.modalTargetIsFile = Files.isRegularFile(this.selectedTreePath);
        this.modalError = null;

        this.buildMoveFolderOptions();
        Path parent = this.modalTargetPath.getParent();
        this.moveSelectedDir = parent != null ? parent.toAbsolutePath().normalize() : ChatLogReader.getSavesRootDir();
        this.moveScroll = 0;

        this.layoutModalWidgets();
    }

    private void layoutModalWidgets() {
        if (this.activeModal == ModalType.NEW_FOLDER || this.activeModal == ModalType.RENAME) {
            this.modalW = Math.min(260, this.width - 24);
            this.modalH = 102;
            this.modalX = (this.width - this.modalW) / 2;
            this.modalY = (this.height - this.modalH) / 2;

            String existingValue = this.modalInputBox != null ? this.modalInputBox.getValue() : "";
            this.modalInputBox = new EditBox(
                    this.font,
                    this.modalX + 14,
                    this.modalY + 28,
                    this.modalW - 28,
                    20,
                    Component.empty()
            );
            this.modalInputBox.setMaxLength(100);
            this.modalInputBox.setValue(existingValue);
            this.modalInputBox.setFocused(true);

            int btnW = (this.modalW - 36) / 2;
            int btnY = this.modalY + this.modalH - 28;
            this.modalConfirmButton = Button.builder(
                            Component.translatable("gui.chatkeeper.logs.modal.confirm"),
                            btn -> this.submitTextModal()
                    )
                    .bounds(this.modalX + 14, btnY, btnW, 20)
                    .build();

            this.modalCancelButton = Button.builder(
                            Component.translatable("gui.chatkeeper.logs.modal.cancel"),
                            btn -> this.closeModal()
                    )
                    .bounds(this.modalX + 22 + btnW, btnY, btnW, 20)
                    .build();
        } else if (this.activeModal == ModalType.MOVE) {
            this.modalW = Math.min(300, this.width - 24);
            this.modalH = Math.min(220, this.height - 32);
            this.modalX = (this.width - this.modalW) / 2;
            this.modalY = (this.height - this.modalH) / 2;

            this.modalInputBox = null;

            this.moveListX = this.modalX + 12;
            this.moveListY = this.modalY + 26;
            this.moveListW = this.modalW - 24;
            this.moveListH = Math.max(40, this.modalH - 72);

            int contentH = this.moveFolderOptions.size() * MOVE_ROW_HEIGHT + 6;
            this.maxMoveScroll = Math.max(0, contentH - this.moveListH);
            this.moveScroll = Mth.clamp(this.moveScroll, 0, this.maxMoveScroll);

            int btnW = (this.modalW - 32) / 2;
            int btnY = this.modalY + this.modalH - 28;
            this.modalConfirmButton = Button.builder(
                            Component.translatable("gui.chatkeeper.logs.modal.move_here"),
                            btn -> this.submitMoveModal()
                    )
                    .bounds(this.modalX + 12, btnY, btnW, 20)
                    .build();

            this.modalCancelButton = Button.builder(
                            Component.translatable("gui.chatkeeper.logs.modal.cancel"),
                            btn -> this.closeModal()
                    )
                    .bounds(this.modalX + 20 + btnW, btnY, btnW, 20)
                    .build();
        }
    }

    private void closeModal() {
        this.activeModal = ModalType.NONE;
        this.modalTargetPath = null;
        this.modalError = null;
        this.modalInputBox = null;
        this.modalConfirmButton = null;
        this.modalCancelButton = null;
        this.moveFolderOptions.clear();
    }

    private void submitTextModal() {
        if (this.modalInputBox == null) {
            return;
        }
        String input = this.modalInputBox.getValue();

        if (this.activeModal == ModalType.NEW_FOLDER) {
            Path parentDir = this.modalTargetPath != null ? this.modalTargetPath : ChatLogReader.getSavesRootDir();
            OperationResult result = ChatLogReader.createFolder(parentDir, input);
            if (result.isSuccess() && result.resultPath() != null) {
                this.collapsedFolders.remove(parentDir.toAbsolutePath().normalize());
                this.selectedTreePath = result.resultPath();
                Path openFile = this.selectedEntry != null ? this.selectedEntry.path() : null;
                this.closeModal();
                this.reloadTreeAndPreserveSelection(openFile);
                this.updateActionButtonStates();
            } else {
                this.setModalErrorFromStatus(result.status());
            }
        } else if (this.activeModal == ModalType.RENAME && this.modalTargetPath != null) {
            Path oldPath = this.modalTargetPath.toAbsolutePath().normalize();
            OperationResult result = ChatLogReader.rename(oldPath, input, this.modalTargetIsFile);
            if (result.isSuccess() && result.resultPath() != null) {
                Path newPath = result.resultPath();
                this.remapPathsAfterRelocation(oldPath, newPath);
                Path openFile = this.selectedEntry != null ? this.selectedEntry.path() : null;
                this.closeModal();
                this.reloadTreeAndPreserveSelection(openFile);
                this.updateActionButtonStates();
            } else {
                this.setModalErrorFromStatus(result.status());
            }
        }
    }

    private void submitMoveModal() {
        if (this.modalTargetPath == null || this.moveSelectedDir == null) {
            return;
        }
        Path oldPath = this.modalTargetPath.toAbsolutePath().normalize();
        Path targetDir = this.moveSelectedDir.toAbsolutePath().normalize();

        OperationResult result = ChatLogReader.move(oldPath, targetDir);
        if (result.isSuccess() && result.resultPath() != null) {
            Path newPath = result.resultPath();
            this.collapsedFolders.remove(targetDir);
            this.remapPathsAfterRelocation(oldPath, newPath);
            Path openFile = this.selectedEntry != null ? this.selectedEntry.path() : null;
            this.closeModal();
            this.reloadTreeAndPreserveSelection(openFile);
            this.updateActionButtonStates();
        } else {
            this.setModalErrorFromStatus(result.status());
        }
    }

    private void setModalErrorFromStatus(OperationStatus status) {
        if (status == OperationStatus.ALREADY_EXISTS) {
            this.modalError = Component.translatable("gui.chatkeeper.logs.error.exists");
        } else {
            this.modalError = Component.translatable("gui.chatkeeper.logs.error.invalid");
        }
    }

    private void remapPathsAfterRelocation(Path oldPath, Path newPath) {
        if (this.selectedTreePath != null) {
            Path normSel = this.selectedTreePath.toAbsolutePath().normalize();
            if (normSel.equals(oldPath)) {
                this.selectedTreePath = newPath;
            } else if (normSel.startsWith(oldPath)) {
                this.selectedTreePath = newPath.resolve(oldPath.relativize(normSel)).normalize();
            }
        }

        if (this.selectedEntry != null) {
            Path normOpen = this.selectedEntry.path().toAbsolutePath().normalize();
            Path updatedOpen = null;
            if (normOpen.equals(oldPath)) {
                updatedOpen = newPath;
            } else if (normOpen.startsWith(oldPath)) {
                updatedOpen = newPath.resolve(oldPath.relativize(normOpen)).normalize();
            }
            if (updatedOpen != null) {
                this.selectedEntry = new LogFileEntry(
                        this.selectedEntry.singleplayer(),
                        this.selectedEntry.categoryHint(),
                        this.selectedEntry.sourceName(),
                        updatedOpen.getFileName().toString(),
                        updatedOpen,
                        this.selectedEntry.depth(),
                        this.selectedEntry.lastModified()
                );
            }
        }

        Set<Path> updatedCollapsed = new HashSet<>();
        for (Path collapsed : this.collapsedFolders) {
            if (collapsed.equals(oldPath)) {
                updatedCollapsed.add(newPath);
            } else if (collapsed.startsWith(oldPath)) {
                updatedCollapsed.add(newPath.resolve(oldPath.relativize(collapsed)).normalize());
            } else {
                updatedCollapsed.add(collapsed);
            }
        }
        this.collapsedFolders.clear();
        this.collapsedFolders.addAll(updatedCollapsed);
    }

    private void buildMoveFolderOptions() {
        this.moveFolderOptions.clear();
        Path root = ChatLogReader.getSavesRootDir();
        this.moveFolderOptions.add(new MoveFolderOption(
                root,
                Component.translatable("gui.chatkeeper.logs.root").getString(),
                0
        ));

        Path excludedDir = (this.modalTargetPath != null && !this.modalTargetIsFile)
                ? this.modalTargetPath.toAbsolutePath().normalize()
                : null;
        this.collectMoveOptions(this.rootNode, excludedDir);
    }

    private void collectMoveOptions(FolderNode parent, @Nullable Path excludedDir) {
        for (FolderNode sub : parent.subFolders()) {
            Path subPath = sub.path().toAbsolutePath().normalize();
            if (excludedDir != null && subPath.startsWith(excludedDir)) {
                continue;
            }
            this.moveFolderOptions.add(new MoveFolderOption(subPath, sub.name(), sub.depth() + 1));
            this.collectMoveOptions(sub, excludedDir);
        }
    }

    private Path resolveTargetParentForNewFolder() {
        if (this.selectedTreePath != null && Files.exists(this.selectedTreePath)) {
            if (Files.isDirectory(this.selectedTreePath)) {
                return this.selectedTreePath;
            }
            Path parent = this.selectedTreePath.getParent();
            if (parent != null) {
                return parent;
            }
        }
        return ChatLogReader.getSavesRootDir();
    }

    private void reloadTreeAndPreserveSelection(@Nullable Path openFilePath) {
        this.rootNode = ChatLogReader.scanTree();
        if (openFilePath != null) {
            this.selectedEntry = ChatLogReader.findFileByPath(this.rootNode, openFilePath);
        } else {
            this.selectedEntry = null;
        }
        if (this.selectedTreePath != null && !Files.exists(this.selectedTreePath)) {
            this.selectedTreePath = this.selectedEntry != null ? this.selectedEntry.path() : null;
        }
        this.rebuildLeftRows();
        this.rebuildWrappedMessages();
    }

    private void setFilterMode(FilterMode mode) {
        if (this.filterMode != mode) {
            this.filterMode = mode;
            this.updateFilterButtonColors();
            this.rebuildLeftRows();
        }
    }

    private void updateFilterButtonColors() {
        this.filterAllButton.setColorMode(
                this.filterMode == FilterMode.ALL ? ColoredButton.ColorMode.GREEN : ColoredButton.ColorMode.DEFAULT
        );
        this.filterSingleplayerButton.setColorMode(
                this.filterMode == FilterMode.SINGLEPLAYER ? ColoredButton.ColorMode.GREEN : ColoredButton.ColorMode.DEFAULT
        );
        this.filterMultiplayerButton.setColorMode(
                this.filterMode == FilterMode.MULTIPLAYER ? ColoredButton.ColorMode.GREEN : ColoredButton.ColorMode.DEFAULT
        );
        this.filterFavoritesButton.setColorMode(
                this.filterMode == FilterMode.FAVORITES ? ColoredButton.ColorMode.GREEN : ColoredButton.ColorMode.DEFAULT
        );
    }

    private void rebuildLeftRows() {
        this.leftRows.clear();

        String lowerQuery = this.searchQuery.trim().toLowerCase(Locale.ROOT);
        FavoritesManager favorites = FavoritesManager.getInstance();
        int totalHeight = 0;

        for (FolderNode topFolder : this.rootNode.subFolders()) {
            if (this.filterMode == FilterMode.SINGLEPLAYER
                    && !(topFolder.isProtected() && "singleplayer".equalsIgnoreCase(topFolder.name()))) {
                continue;
            }
            if (this.filterMode == FilterMode.MULTIPLAYER
                    && !(topFolder.isProtected() && "multiplayer".equalsIgnoreCase(topFolder.name()))) {
                continue;
            }
            totalHeight += this.appendFolderRows(topFolder, lowerQuery);
        }

        if (this.filterMode == FilterMode.ALL || this.filterMode == FilterMode.FAVORITES) {
            List<LogFileEntry> rootFiles = this.orderFilesByFavorite(this.rootNode.files(), favorites);
            for (LogFileEntry rootFile : rootFiles) {
                if (this.filterMode == FilterMode.FAVORITES && !favorites.isFavorite(rootFile.path())) {
                    continue;
                }
                if (!lowerQuery.isEmpty()
                        && !rootFile.fileName().toLowerCase(Locale.ROOT).contains(lowerQuery)
                        && !rootFile.containsText(lowerQuery)) {
                    continue;
                }
                this.leftRows.add(new FileRow(rootFile));
                totalHeight += FILE_ROW_HEIGHT;
            }
        }

        int viewportHeight = Math.max(1, this.leftPanelHeight - 8);
        this.maxLeftScroll = Math.max(0, totalHeight - viewportHeight);
        this.leftScroll = Mth.clamp(this.leftScroll, 0, this.maxLeftScroll);
    }

    private int appendFolderRows(FolderNode folder, String lowerQuery) {
        FavoritesManager favorites = FavoritesManager.getInstance();
        boolean favoritesOnly = this.filterMode == FilterMode.FAVORITES;

        int visibleFiles = this.countMatchingFiles(folder, lowerQuery, favoritesOnly);
        boolean folderNameMatches = !lowerQuery.isEmpty()
                && folder.name().toLowerCase(Locale.ROOT).contains(lowerQuery);

        if (favoritesOnly) {
            if (visibleFiles == 0) {
                return 0;
            }
        } else if (!lowerQuery.isEmpty() && visibleFiles == 0 && !folderNameMatches) {
            return 0;
        }

        boolean collapsed = this.collapsedFolders.contains(folder.path());
        this.leftRows.add(new FolderRow(folder, visibleFiles, collapsed));
        int height = FOLDER_ROW_HEIGHT;

        if (!collapsed) {
            String childQuery = (folderNameMatches && !favoritesOnly) ? "" : lowerQuery;
            for (FolderNode sub : folder.subFolders()) {
                height += this.appendFolderRows(sub, childQuery);
            }

            List<LogFileEntry> orderedFiles = this.orderFilesByFavorite(folder.files(), favorites);
            for (LogFileEntry file : orderedFiles) {
                if (favoritesOnly && !favorites.isFavorite(file.path())) {
                    continue;
                }
                if (!lowerQuery.isEmpty()
                        && !folderNameMatches
                        && !file.fileName().toLowerCase(Locale.ROOT).contains(lowerQuery)
                        && !file.containsText(lowerQuery)) {
                    continue;
                }
                this.leftRows.add(new FileRow(file));
                height += FILE_ROW_HEIGHT;
            }
        }

        return height;
    }

    private List<LogFileEntry> orderFilesByFavorite(List<LogFileEntry> files, FavoritesManager favorites) {
        if (files.size() <= 1) {
            return files;
        }
        List<LogFileEntry> favs = new ArrayList<>();
        List<LogFileEntry> regular = new ArrayList<>();
        for (LogFileEntry entry : files) {
            if (favorites.isFavorite(entry.path())) {
                favs.add(entry);
            } else {
                regular.add(entry);
            }
        }
        favs.addAll(regular);
        return favs;
    }

    private int countMatchingFiles(FolderNode folder, String lowerQuery, boolean favoritesOnly) {
        FavoritesManager favorites = FavoritesManager.getInstance();
        boolean folderMatches = !lowerQuery.isEmpty()
                && folder.name().toLowerCase(Locale.ROOT).contains(lowerQuery);

        int count = 0;
        for (FolderNode sub : folder.subFolders()) {
            count += this.countMatchingFiles(sub, (folderMatches && !favoritesOnly) ? "" : lowerQuery, favoritesOnly);
        }
        for (LogFileEntry file : folder.files()) {
            if (favoritesOnly && !favorites.isFavorite(file.path())) {
                continue;
            }
            if (lowerQuery.isEmpty()
                    || folderMatches
                    || file.fileName().toLowerCase(Locale.ROOT).contains(lowerQuery)
                    || file.containsText(lowerQuery)) {
                count++;
            }
        }
        return count;
    }

    private void rebuildWrappedMessages() {
        this.wrappedMessages.clear();

        if (this.selectedEntry == null) {
            this.rightScroll = 0;
            this.maxRightScroll = 0;
            return;
        }

        int wrapWidth = Math.max(40, this.rightWidth - 20);
        String lowerQuery = this.searchQuery.trim().toLowerCase(Locale.ROOT);
        int cursorY = 0;

        for (String rawLine : this.selectedEntry.getLines()) {
            boolean matches = !lowerQuery.isEmpty() && rawLine.toLowerCase(Locale.ROOT).contains(lowerQuery);
            Component styled = this.formatLogLine(rawLine);
            List<FormattedCharSequence> split = this.font.split(styled, wrapWidth);
            if (split.isEmpty()) {
                split = List.of(FormattedCharSequence.EMPTY);
            }
            int height = split.size() * LINE_HEIGHT;
            this.wrappedMessages.add(new WrappedMessage(rawLine, matches, split, cursorY, cursorY + height));
            cursorY += height;
        }

        int contentHeight = Math.max(1, this.rightPanelHeight - RIGHT_HEADER_HEIGHT - 8);
        this.maxRightScroll = Math.max(0, cursorY - contentHeight);
        this.rightScroll = Mth.clamp(this.rightScroll, 0, this.maxRightScroll);
    }

    private Component formatLogLine(String rawLine) {
        if (TIMESTAMP_PREFIX.matcher(rawLine).matches()) {
            String prefix = rawLine.substring(0, 10);
            String message = rawLine.substring(10);
            return Component.literal(prefix)
                    .withStyle(style -> style.withColor(0x999999))
                    .append(Component.literal(message).withStyle(style -> style.withColor(0xFFFFFF)));
        }
        return Component.literal(rawLine).withStyle(style -> style.withColor(0xFFFFFF));
    }

    private void onCopyAllPressed() {
        if (this.selectedEntry == null || this.minecraft == null) {
            return;
        }
        String joined = String.join("\n", this.selectedEntry.getLines());
        this.minecraft.keyboardHandler.setClipboard(joined);
        this.copiedUntilMs = System.currentTimeMillis() + 2000L;
    }

    private void onExportPressed() {
        if (this.selectedEntry == null || this.exportInProgress) {
            return;
        }

        LogFileEntry entryToExport = this.selectedEntry;
        String dialogTitle = Component.translatable("gui.chatkeeper.logs.export.dialog_title").getString();
        String defaultPath = Path.of(System.getProperty("user.home"), entryToExport.fileName()).toString();
        List<String> lines = entryToExport.getLines();

        String sourcePrefix = switch (entryToExport.categoryHint()) {
            case SINGLEPLAYER -> "Singleplayer / ";
            case MULTIPLAYER -> "Multiplayer / ";
            default -> "";
        };
        String header = "=== Chat Keeper | Source: " + sourcePrefix + entryToExport.sourceName() + " ===";

        this.exportInProgress = true;
        this.updateActionButtonStates();

        CompletableFuture.runAsync(() -> {
            String chosenPath;
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer filters = stack.mallocPointer(1);
                filters.put(stack.UTF8("*.txt"));
                filters.flip();
                chosenPath = TinyFileDialogs.tinyfd_saveFileDialog(
                        dialogTitle,
                        defaultPath,
                        filters,
                        "Text Files (*.txt)"
                );
            }

            if (chosenPath != null && !chosenPath.isBlank()) {
                Path target = Path.of(chosenPath);
                try {
                    if (target.getParent() != null) {
                        Files.createDirectories(target.getParent());
                    }
                    try (BufferedWriter writer = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
                        writer.write(header);
                        writer.newLine();
                        writer.newLine();
                        for (String line : lines) {
                            writer.write(line);
                            writer.newLine();
                        }
                    }
                    Minecraft.getInstance().execute(() ->
                            ToastHelper.showSavedToast("toast.chatkeeper.exported.title", target.toString())
                    );
                } catch (IOException e) {
                    ChatKeeperClient.LOGGER.error("Failed to export chat log to {}", target, e);
                }
            }
        }).whenComplete((ignored, error) -> {
            if (error != null) {
                ChatKeeperClient.LOGGER.error("Export dialog failed", error);
            }
            Minecraft.getInstance().execute(() -> {
                this.exportInProgress = false;
                this.updateActionButtonStates();
            });
        });
    }

    private void onOpenFolderPressed() {
        Path folderToOpen = null;
        if (this.selectedTreePath != null && Files.exists(this.selectedTreePath)) {
            folderToOpen = Files.isDirectory(this.selectedTreePath)
                    ? this.selectedTreePath
                    : this.selectedTreePath.getParent();
        } else if (this.selectedEntry != null) {
            folderToOpen = this.selectedEntry.path().getParent();
        }

        if (folderToOpen == null || !Files.isDirectory(folderToOpen)) {
            folderToOpen = ChatLogReader.getSavesRootDir();
            try {
                Files.createDirectories(folderToOpen);
            } catch (IOException e) {
                ChatKeeperClient.LOGGER.error("Failed to create saves root directory {}", folderToOpen, e);
            }
        }

        Util.getPlatform().openFile(folderToOpen.toFile());
    }

    private void onDeletePressed() {
        Path targetToDelete = this.resolveDeletableTarget();
        if (targetToDelete == null) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now > this.deleteConfirmUntilMs) {
            this.deleteConfirmUntilMs = now + 3000L;
            this.deleteButton.setMessage(Component.translatable("gui.chatkeeper.logs.delete_confirm"));
            this.deleteButton.setColorMode(ColoredButton.ColorMode.RED);
            return;
        }

        if (ChatLogReader.delete(targetToDelete)) {
            Path normDeleted = targetToDelete.toAbsolutePath().normalize();
            if (this.selectedTreePath != null && this.selectedTreePath.toAbsolutePath().normalize().startsWith(normDeleted)) {
                this.selectedTreePath = null;
            }
            Path nextOpenFile = this.selectedEntry != null ? this.selectedEntry.path() : null;
            if (nextOpenFile != null && nextOpenFile.toAbsolutePath().normalize().startsWith(normDeleted)) {
                nextOpenFile = null;
                this.rightScroll = 0;
            }
            this.reloadTreeAndPreserveSelection(nextOpenFile);
        }
        this.resetDeleteConfirm();
        this.updateActionButtonStates();
    }

    @Nullable
    private Path resolveDeletableTarget() {
        Path candidate = this.selectedTreePath != null
                ? this.selectedTreePath
                : (this.selectedEntry != null ? this.selectedEntry.path() : null);
        if (candidate == null || ChatLogReader.isProtectedPath(candidate) || !Files.exists(candidate)) {
            return null;
        }
        return candidate;
    }

    private void updateDeleteConfirmTimeout() {
        if (this.deleteConfirmUntilMs > 0L && System.currentTimeMillis() > this.deleteConfirmUntilMs) {
            this.resetDeleteConfirm();
        }
    }

    private void resetDeleteConfirm() {
        this.deleteConfirmUntilMs = 0L;
        if (this.deleteButton != null) {
            this.deleteButton.setMessage(Component.translatable("gui.chatkeeper.logs.delete"));
            this.deleteButton.setColorMode(ColoredButton.ColorMode.DEFAULT);
        }
    }

    private void updateActionButtonStates() {
        boolean hasOpenFile = this.selectedEntry != null;
        boolean canModifySelected = this.selectedTreePath != null
                && Files.exists(this.selectedTreePath)
                && !ChatLogReader.isProtectedPath(this.selectedTreePath);
        boolean canDelete = this.resolveDeletableTarget() != null;

        this.newFolderButton.active = true;
        this.renameButton.active = canModifySelected;
        this.moveButton.active = canModifySelected;

        this.copyAllButton.active = hasOpenFile;
        this.exportButton.active = hasOpenFile && !this.exportInProgress;
        this.deleteButton.active = canDelete;
        this.openFolderButton.active = true;
        this.backButton.active = true;
    }

    private String truncateToWidth(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int ellipsisWidth = this.font.width(ellipsis);
        if (maxWidth <= ellipsisWidth) {
            return this.font.plainSubstrByWidth(text, Math.max(0, maxWidth));
        }
        return this.font.plainSubstrByWidth(text, maxWidth - ellipsisWidth) + ellipsis;
    }

    private enum FilterMode {
        ALL,
        SINGLEPLAYER,
        MULTIPLAYER,
        FAVORITES
    }

    private enum ModalType {
        NONE,
        NEW_FOLDER,
        RENAME,
        MOVE
    }

    private sealed interface LeftRow permits FolderRow, FileRow {
        int height();

        int depth();

        Path path();
    }

    private record FolderRow(
            FolderNode node,
            int visibleFileCount,
            boolean collapsed
    ) implements LeftRow {
        @Override
        public int height() {
            return FOLDER_ROW_HEIGHT;
        }

        @Override
        public int depth() {
            return this.node.depth();
        }

        @Override
        public Path path() {
            return this.node.path();
        }
    }

    private record FileRow(LogFileEntry entry) implements LeftRow {
        @Override
        public int height() {
            return FILE_ROW_HEIGHT;
        }

        @Override
        public int depth() {
            return this.entry.depth();
        }

        @Override
        public Path path() {
            return this.entry.path();
        }
    }

    private record MoveFolderOption(Path path, String displayName, int depth) {
    }

    private record WrappedMessage(
            String rawLine,
            boolean matchesSearch,
            List<FormattedCharSequence> lines,
            int startOffsetY,
            int endOffsetY
    ) {
    }
}