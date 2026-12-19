package net.fabric.hex00.chatkeeper.client.mixin;

import net.fabric.hex00.chatkeeper.client.chat.ChatBuffer;
import net.fabric.hex00.chatkeeper.client.chat.ChatComponentSelectionAccess;
import net.fabric.hex00.chatkeeper.client.chat.ChatEntry;
import net.fabric.hex00.chatkeeper.client.chat.ChatSelectionManager;
import net.minecraft.ChatFormatting;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.GuiMessageTag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.ComponentRenderUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin implements ChatComponentSelectionAccess {

	@Shadow
	@Final
	private Minecraft minecraft;

	@Shadow
	@Final
	private List<GuiMessage> allMessages;

	@Shadow
	@Final
	private List<GuiMessage.Line> trimmedMessages;

	@Shadow
	private int chatScrollbarPos;

	@Shadow
	protected abstract double screenToChatX(double x);

	@Shadow
	protected abstract double screenToChatY(double y);

	@Shadow
	protected abstract int getMessageLineIndexAt(double chatX, double chatY);

	@Shadow
	protected abstract int getLineHeight();

	@Shadow
	public abstract int getLinesPerPage();

	@Shadow
	public abstract int getWidth();

	@Shadow
	public abstract double getScale();

	@Unique
	@Nullable
	private ChatEntry chatkeeper$pendingEntry;

	@Inject(
			method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V",
			at = @At("HEAD")
	)
	private void chatkeeper$onAddMessageHead(
			Component component,
			@Nullable MessageSignature signature,
			@Nullable GuiMessageTag tag,
			CallbackInfo ci
	) {
		this.chatkeeper$pendingEntry = null;
		if (component == null) {
			return;
		}
		String stripped = ChatFormatting.stripFormatting(component.getString());
		if (stripped != null) {
			this.chatkeeper$pendingEntry = ChatBuffer.getInstance().addMessageAndGet(stripped);
		}
	}

	@Inject(
			method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V",
			at = @At("TAIL")
	)
	private void chatkeeper$onAddMessageTail(
			Component component,
			@Nullable MessageSignature signature,
			@Nullable GuiMessageTag tag,
			CallbackInfo ci
	) {
		if (this.chatkeeper$pendingEntry != null && !this.allMessages.isEmpty()) {
			ChatBuffer.getInstance().linkGuiMessage(this.allMessages.get(0), this.chatkeeper$pendingEntry);
			this.chatkeeper$pendingEntry = null;
		}
	}

	@Inject(
			method = "render(Lnet/minecraft/client/gui/GuiGraphics;IIIZ)V",
			at = @At("TAIL")
	)
	private void chatkeeper$onRenderTail(
			GuiGraphics guiGraphics,
			int tickCount,
			int mouseX,
			int mouseY,
			boolean focused,
			CallbackInfo ci
	) {
		if (!focused || !ChatSelectionManager.getInstance().isActive() || this.trimmedMessages.isEmpty()) {
			return;
		}

		int visibleCount = Math.min(this.getLinesPerPage(), this.trimmedMessages.size() - this.chatScrollbarPos);
		if (visibleCount <= 0) {
			return;
		}

		float scale = (float) this.getScale();
		int scaledWidth = Mth.ceil((double) this.getWidth() / (double) scale);
		int guiHeight = guiGraphics.guiHeight();
		int lineHeight = this.getLineHeight();
		int bottomY = Mth.floor((float) (guiHeight - 40) / scale);

		ChatEntry[] visibleEntries = this.chatkeeper$buildVisibleLineMap(this.chatScrollbarPos, visibleCount);
		ChatSelectionManager selection = ChatSelectionManager.getInstance();

		guiGraphics.pose().pushPose();
		guiGraphics.pose().scale(scale, scale, 1.0F);
		guiGraphics.pose().translate(4.0F, 0.0F, 0.0F);

		for (int r = 0; r < visibleCount; r++) {
			ChatEntry entry = visibleEntries[r];
			if (entry != null && selection.isSelected(entry)) {
				int yBottom = bottomY - r * lineHeight;
				int yTop = yBottom - lineHeight;
				guiGraphics.fill(-4, yTop, scaledWidth + 4 + 4, yBottom, 0x5533B5E5);
			}
		}

		guiGraphics.pose().popPose();
	}

	@Override
	public int chatkeeper$getLineIndexAt(double mouseX, double mouseY, boolean ignoreHorizontalBounds) {
		double chatX = ignoreHorizontalBounds ? 0.0D : this.screenToChatX(mouseX);
		double chatY = this.screenToChatY(mouseY);
		return this.getMessageLineIndexAt(chatX, chatY);
	}

	@Override
	@Nullable
	public ChatEntry chatkeeper$getEntryAtLineIndex(int lineIndex) {
		if (lineIndex < 0 || lineIndex >= this.trimmedMessages.size()) {
			return null;
		}

		int wrapWidth = Mth.floor((double) this.getWidth() / this.getScale());
		int cursor = 0;

		for (GuiMessage guiMessage : this.allMessages) {
			int lineCount = this.chatkeeper$countWrappedLines(guiMessage, wrapWidth);
			int msgEnd = Math.min(cursor + lineCount, this.trimmedMessages.size());
			if (lineIndex >= cursor && lineIndex < msgEnd) {
				return ChatBuffer.getInstance().getEntryForMessage(guiMessage);
			}
			cursor = msgEnd;
			if (cursor >= this.trimmedMessages.size()) {
				break;
			}
		}

		return null;
	}

	@Override
	@Nullable
	public ChatEntry chatkeeper$getEntryAt(double mouseX, double mouseY) {
		int lineIndex = this.chatkeeper$getLineIndexAt(mouseX, mouseY, false);
		return this.chatkeeper$getEntryAtLineIndex(lineIndex);
	}

	@Unique
	private ChatEntry[] chatkeeper$buildVisibleLineMap(int startLine, int count) {
		ChatEntry[] result = new ChatEntry[count];
		int wrapWidth = Mth.floor((double) this.getWidth() / this.getScale());
		int cursor = 0;
		int endLine = startLine + count;

		for (GuiMessage guiMessage : this.allMessages) {
			int lineCount = this.chatkeeper$countWrappedLines(guiMessage, wrapWidth);
			int msgEnd = Math.min(cursor + lineCount, this.trimmedMessages.size());

			if (msgEnd > startLine) {
				ChatEntry entry = ChatBuffer.getInstance().getEntryForMessage(guiMessage);
				int fillFrom = Math.max(cursor, startLine);
				int fillTo = Math.min(msgEnd, endLine);
				for (int idx = fillFrom; idx < fillTo; idx++) {
					result[idx - startLine] = entry;
				}
			}

			cursor = msgEnd;
			if (cursor >= endLine || cursor >= this.trimmedMessages.size()) {
				break;
			}
		}

		return result;
	}

	@Unique
	private int chatkeeper$countWrappedLines(GuiMessage guiMessage, int baseWrapWidth) {
		int msgWidth = baseWrapWidth;
		GuiMessageTag.Icon icon = guiMessage.icon();
		if (icon != null) {
			msgWidth -= icon.width + 4 + 2;
		}
		msgWidth = Math.max(msgWidth, 1);

		int count = ComponentRenderUtils.wrapComponents(
				guiMessage.content(),
				msgWidth,
				this.minecraft.font
		).size();
		return Math.max(count, 1);
	}
}