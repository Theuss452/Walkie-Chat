package com.Theus452.walkietalkie.channel;

import com.Theus452.walkietalkie.item.WalkieTalkieItem;
import com.Theus452.walkietalkie.block.WalkieTalkieBlockEntity;
import com.Theus452.walkietalkie.networking.WalkieBlockRegistry;
import com.Theus452.walkietalkie.networking.WalkieNetworkHandler;
import com.Theus452.walkietalkie.networking.packet.ChannelActionType;
import com.Theus452.walkietalkie.sound.ModSounds;
import com.Theus452.walkietalkie.util.ConnectionManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

public final class ChannelManager {

    private ChannelManager() {
    }

    public static void createChannel(
            ServerPlayer player,
            InteractionHand hand,
            String rawFrequency,
            String rawName,
            boolean passwordProtected,
            String password,
            long requestId
    ) {
        String frequency = normalizeFrequency(rawFrequency);
        String name = normalizeName(rawName);
        if (!isValidFrequency(frequency)) {
            sendResult(player, false, "", "gui.walkietalkie.error.frequency", ChannelActionType.CREATE, requestId);
            return;
        }
        if (!isValidName(name)) {
            sendResult(player, false, "", "gui.walkietalkie.error.name", ChannelActionType.CREATE, requestId);
            return;
        }
        if (passwordProtected && !isValidPassword(password)) {
            sendResult(player, false, "", "gui.walkietalkie.error.password_length", ChannelActionType.CREATE, requestId);
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof WalkieTalkieItem)) {
            sendResult(player, false, "", "gui.walkietalkie.error.item", ChannelActionType.CREATE, requestId);
            return;
        }
        ChannelRegistry registry = ChannelRegistry.get(player.server);
        if (registry.getChannel(frequency) != null) {
            sendResult(player, false, "", "gui.walkietalkie.error.frequency_used", ChannelActionType.CREATE, requestId);
            return;
        }
        for (ChannelRegistry.ChannelDefinition definition : registry.getChannels()) {
            if (definition.name().equalsIgnoreCase(name)) {
                sendResult(player, false, "", "gui.walkietalkie.error.name_used", ChannelActionType.CREATE, requestId);
                return;
            }
        }
        ChannelRegistry.ChannelDefinition definition = registry.create(
                frequency,
                name,
                player.getUUID(),
                player.getDisplayName().getString(),
                passwordProtected,
                password
        );
        if (definition == null) {
            sendResult(player, false, "", "gui.walkietalkie.error.frequency_used", ChannelActionType.CREATE, requestId);
            return;
        }
        if (passwordProtected) {
            grantAccess(player, frequency);
        }
        WalkieBlockRegistry.clearRevocation(player.getUUID(), frequency);
        tune(player, hand, frequency);
        sendResult(player, true, frequency, "gui.walkietalkie.success.created", ChannelActionType.CREATE, requestId);
        ConnectionManager.syncActiveChannels(player.server);
    }

    public static void joinChannel(
            ServerPlayer player,
            InteractionHand hand,
            String rawFrequency,
            String password,
            long requestId
    ) {
        String frequency = normalizeFrequency(rawFrequency);
        if (!isValidFrequency(frequency)) {
            sendResult(player, false, "", "gui.walkietalkie.error.frequency", ChannelActionType.JOIN, requestId);
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof WalkieTalkieItem)) {
            sendResult(player, false, "", "gui.walkietalkie.error.item", ChannelActionType.JOIN, requestId);
            return;
        }
        ChannelRegistry.ChannelDefinition definition = ChannelRegistry.get(player.server).getChannel(frequency);
        if (definition == null) {
            sendResult(player, false, "", "gui.walkietalkie.error.channel_not_found", ChannelActionType.JOIN, requestId);
            return;
        }
        if (definition.passwordProtected()) {
            if (!definition.matchesPassword(password)) {
                sendResult(player, false, "", "gui.walkietalkie.error.password", ChannelActionType.JOIN, requestId);
                return;
            }
            grantAccess(player, frequency);
        }
        WalkieBlockRegistry.clearRevocation(player.getUUID(), frequency);
        tune(player, hand, frequency);
        sendResult(player, true, frequency, "gui.walkietalkie.success.joined", ChannelActionType.JOIN, requestId);
        ConnectionManager.syncActiveChannels(player.server);
    }

    public static void setFrequency(
            ServerPlayer player,
            InteractionHand hand,
            String rawFrequency,
            long requestId
    ) {
        String frequency = normalizeFrequency(rawFrequency);
        if (!frequency.isEmpty()) {
            sendResult(player, false, "", "gui.walkietalkie.error.channel_not_found", ChannelActionType.JOIN, requestId);
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof WalkieTalkieItem)) {
            sendResult(player, false, "", "gui.walkietalkie.error.item", ChannelActionType.LEAVE, requestId);
            return;
        }
        String oldFrequency = WalkieTalkieItem.getFrequency(stack);
        if (!oldFrequency.isEmpty()) {
            tune(player, hand, "");
        }
        sendResult(player, true, "", "gui.walkietalkie.success.left", ChannelActionType.LEAVE, requestId);
        ConnectionManager.syncActiveChannels(player.server);
    }

    public static void createBlockChannel(
            ServerPlayer player,
            BlockPos pos,
            String rawFrequency,
            String rawName,
            long requestId
    ) {
        createBlockChannel(player, pos, rawFrequency, rawName, false, "", requestId);
    }

    public static void createBlockChannel(
            ServerPlayer player,
            BlockPos pos,
            String rawFrequency,
            String rawName,
            boolean passwordProtected,
            String password,
            long requestId
    ) {
        WalkieTalkieBlockEntity block = getControllableBlock(player, pos, ChannelActionType.CREATE, requestId);
        if (block == null) {
            return;
        }
        boolean isOwner = block.ownerUUID == null || block.ownerUUID.equals(player.getUUID());
        if (!isOwner) {
            sendResult(player, false, "", "message.walkietalkie.block.not_owner", ChannelActionType.CREATE, requestId);
            return;
        }
        String frequency = normalizeFrequency(rawFrequency);
        String name = normalizeName(rawName);
        if (!isValidFrequency(frequency)) {
            sendResult(player, false, "", "gui.walkietalkie.error.frequency", ChannelActionType.CREATE, requestId);
            return;
        }
        if (!isValidName(name)) {
            sendResult(player, false, "", "gui.walkietalkie.error.name", ChannelActionType.CREATE, requestId);
            return;
        }
        if (passwordProtected && !isValidPassword(password)) {
            sendResult(player, false, "", "gui.walkietalkie.error.password", ChannelActionType.CREATE, requestId);
            return;
        }
        ChannelRegistry registry = ChannelRegistry.get(player.server);
        if (registry.getChannel(frequency) != null) {
            sendResult(player, false, "", "gui.walkietalkie.error.frequency_used", ChannelActionType.CREATE, requestId);
            return;
        }
        for (ChannelRegistry.ChannelDefinition definition : registry.getChannels()) {
            if (definition.name().equalsIgnoreCase(name)) {
                sendResult(player, false, "", "gui.walkietalkie.error.name_used", ChannelActionType.CREATE, requestId);
                return;
            }
        }
        ChannelRegistry.ChannelDefinition definition = registry.create(
                frequency,
                name,
                player.getUUID(),
                player.getDisplayName().getString(),
                passwordProtected,
                password
        );
        if (definition == null) {
            sendResult(player, false, "", "gui.walkietalkie.error.frequency_used", ChannelActionType.CREATE, requestId);
            return;
        }
        WalkieBlockRegistry.clearRevocation(player.getUUID(), frequency);
        tuneBlock(player, block, frequency, definition.name());
        block.addConnectedPlayer(player.getUUID());
        registry.addMember(frequency, player.getUUID(), player.getDisplayName().getString(), player.server);
        sendResult(player, true, frequency, "gui.walkietalkie.success.created", ChannelActionType.CREATE, requestId);
        player.sendSystemMessage(Component.translatable("message.walkietalkie.join.self", frequency).withStyle(ChatFormatting.GREEN));
        ConnectionManager.syncActiveChannels(player.server);
    }

    public static void joinBlockChannel(ServerPlayer player, BlockPos pos, String rawFrequency, String password, long requestId) {
        WalkieTalkieBlockEntity block = com.Theus452.walkietalkie.util.WalkieSecurity.interactableWalkieBlock(player, pos);
        if (block == null) {
            sendResult(player, false, "", "gui.walkietalkie.error.item", ChannelActionType.JOIN, requestId);
            return;
        }
        String frequency = normalizeFrequency(rawFrequency);
        if (!isValidFrequency(frequency)) {
            sendResult(player, false, "", "gui.walkietalkie.error.frequency", ChannelActionType.JOIN, requestId);
            return;
        }
        boolean isOwner = block.ownerUUID == null || block.ownerUUID.equals(player.getUUID());
        if (!isOwner && !block.getFrequency().isEmpty() && !block.getFrequency().equals(frequency)) {
            sendResult(player, false, "", "message.walkietalkie.block.not_owner", ChannelActionType.JOIN, requestId);
            return;
        }
        ChannelRegistry registry = ChannelRegistry.get(player.server);
        ChannelRegistry.ChannelDefinition definition = registry.getChannel(frequency);
        if (definition == null) {
            sendResult(player, false, "", "gui.walkietalkie.error.channel_not_found", ChannelActionType.JOIN, requestId);
            return;
        }
        boolean alreadyOnFrequency = registry.isMember(frequency, player.getUUID())
                || isPlayerOnFrequency(player, frequency);
        if (definition.passwordProtected()) {
            if (!definition.matchesPassword(password)) {
                sendResult(player, false, "", "gui.walkietalkie.error.password", ChannelActionType.JOIN, requestId);
                return;
            }
            grantAccess(player, frequency);
        }
        WalkieBlockRegistry.clearRevocation(player.getUUID(), frequency);
        if (isOwner) {
            tuneBlock(player, block, frequency, definition.name());
        }
        block.addConnectedPlayer(player.getUUID());
        registry.addMember(frequency, player.getUUID(), player.getDisplayName().getString(), player.server);
        block.playReceiveSound((ServerPlayer) null);
        sendResult(player, true, frequency, "gui.walkietalkie.success.joined", ChannelActionType.JOIN, requestId);
        if (!alreadyOnFrequency) {
            player.sendSystemMessage(Component.translatable("message.walkietalkie.join.self", frequency).withStyle(ChatFormatting.GREEN));
            Component joinMessage = Component.literal("[Walkie-Talkie] ").withStyle(ChatFormatting.GREEN)
                    .append(Component.translatable("message.walkietalkie.join.other", player.getDisplayName())
                            .withStyle(ChatFormatting.YELLOW));
            for (ServerPlayer otherPlayer : player.server.getPlayerList().getPlayers()) {
                if (otherPlayer != player && com.Theus452.walkietalkie.util.WalkieMessageHelper.isAudibleOnFrequency(otherPlayer, frequency)) {
                    otherPlayer.sendSystemMessage(joinMessage);
                }
            }
        }
        ConnectionManager.syncActiveChannels(player.server);
    }

    public static void joinBlockChannel(ServerPlayer player, BlockPos pos, String rawFrequency, long requestId) {
        joinBlockChannel(player, pos, rawFrequency, "", requestId);
    }

    public static void leaveBlockChannel(ServerPlayer player, BlockPos pos, long requestId) {
        WalkieTalkieBlockEntity block = com.Theus452.walkietalkie.util.WalkieSecurity.interactableWalkieBlock(player, pos);
        if (block == null) {
            sendResult(player, false, "", "gui.walkietalkie.error.item", ChannelActionType.LEAVE, requestId);
            return;
        }
        String oldFreq = block.getFrequency();
        if (!oldFreq.isEmpty()) {
            boolean isOwner = block.ownerUUID != null && block.ownerUUID.equals(player.getUUID());
            if (isOwner) {
                block.setFrequency("");
                block.setChannelName("");
                block.clearConnectedPlayers();
            } else {
                block.removeConnectedPlayer(player.getUUID());
            }
            boolean stillOnFrequency = hasTunedWalkie(player, oldFreq)
                    || WalkieBlockRegistry.getOwnedBlockCount(player.getUUID(), oldFreq) > 0
                    || WalkieBlockRegistry.isPlayerConnectedToAnyBlock(player.getUUID(), oldFreq);
            if (!stillOnFrequency) {
                ConnectionManager.cancelDisconnect(player, oldFreq);
                ChannelRegistry.get(player.server).removeMember(oldFreq, player.getUUID(), player.server);
                Component leaveMessage = Component.literal("[Walkie-Talkie] ").withStyle(ChatFormatting.GREEN)
                        .append(Component.translatable("message.walkietalkie.leave.other", player.getDisplayName())
                                .withStyle(ChatFormatting.YELLOW));
                for (ServerPlayer otherPlayer : player.server.getPlayerList().getPlayers()) {
                    if (otherPlayer != player && com.Theus452.walkietalkie.util.WalkieMessageHelper.isAudibleOnFrequency(otherPlayer, oldFreq)) {
                        otherPlayer.sendSystemMessage(leaveMessage);
                    }
                }
            }
            ConnectionManager.removeEmptyChannels(player.server);
        }
        sendResult(player, true, "", "gui.walkietalkie.success.left", ChannelActionType.LEAVE, requestId);
        ConnectionManager.syncActiveChannels(player.server);
    }

    public static void disconnectAllOwnedBlocks(ServerPlayer player, String rawFrequency, long requestId) {
        String frequency = normalizeFrequency(rawFrequency);
        if (player == null || frequency.isEmpty()) {
            return;
        }
        WalkieBlockRegistry.disconnectAllForOwner(player.server, player.getUUID(), frequency);
        if (!hasTunedWalkie(player, frequency) && !WalkieBlockRegistry.isPlayerConnectedToAnyBlock(player.getUUID(), frequency)) {
            ConnectionManager.cancelDisconnect(player, frequency);
            ChannelRegistry.get(player.server).removeMember(frequency, player.getUUID(), player.server);
        }
        ConnectionManager.removeEmptyChannels(player.server);
        sendResult(player, true, "", "gui.walkietalkie.success.left", ChannelActionType.DISCONNECT_ALL, requestId);
        ConnectionManager.syncActiveChannels(player.server);
    }

    public static boolean isPlayerOnFrequency(ServerPlayer player, String frequency) {
        if (player == null || frequency == null || frequency.isEmpty()) {
            return false;
        }
        if (ChannelRegistry.get(player.server).getChannel(frequency) == null
                && !WalkieBlockRegistry.hasFrequency(frequency)) {
            return false;
        }
        if (!canAccess(player, frequency)) {
            return false;
        }
        if (hasTunedWalkie(player, frequency)) {
            return true;
        }
        if (WalkieBlockRegistry.hasOwnedFrequency(player.getUUID(), frequency)) {
            return true;
        }
        return WalkieBlockRegistry.isPlayerConnectedToAnyBlock(player.getUUID(), frequency);
    }

    public static boolean isLockedPrivate(ServerPlayer player, String frequency) {
        if (player == null || frequency == null || frequency.isEmpty() || player.server == null) {
            return false;
        }
        ChannelRegistry.ChannelDefinition definition = ChannelRegistry.get(player.server).getChannel(frequency);
        if (definition == null || !definition.passwordProtected()) {
            return false;
        }
        return !hasAccess(player, frequency);
    }

    public static boolean canAccess(ServerPlayer player, String frequency) {
        if (frequency == null || frequency.isEmpty() || !isValidFrequency(frequency)) {
            return false;
        }
        ChannelRegistry.ChannelDefinition definition = ChannelRegistry.get(player.server).getChannel(frequency);
        if (definition == null) {
            return true;
        }
        return !definition.passwordProtected() || hasAccess(player, frequency);
    }

    public static boolean hasTunedWalkie(ServerPlayer player, String frequency) {
        if (player == null || frequency == null || frequency.isEmpty() || player.server == null) {
            return false;
        }
        if (ChannelRegistry.get(player.server).getChannel(frequency) == null
                && !WalkieBlockRegistry.hasFrequency(frequency)) {
            return false;
        }
        if (!canAccess(player, frequency)) {
            return false;
        }
        for (ItemStack stack : player.getInventory().items) {
            if (stack.getItem() instanceof WalkieTalkieItem && frequency.equals(WalkieTalkieItem.getFrequency(stack))) {
                return true;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (stack.getItem() instanceof WalkieTalkieItem && frequency.equals(WalkieTalkieItem.getFrequency(stack))) {
                return true;
            }
        }
        return false;
    }

    public static void revokeAccess(ServerPlayer player, String frequency) {
        ChannelRegistry.get(player.server).revokeAccess(player.getUUID(), frequency);
    }

    public static void revokeFrequencyAccess(MinecraftServer server, String frequency) {
        ChannelRegistry.get(server).revokeFrequencyAccess(frequency);
    }

    public static void sanitizePlayerWalkies(ServerPlayer player) {
        boolean changed = false;
        changed |= sanitizeStacks(player, player.getInventory().items);
        changed |= sanitizeStacks(player, player.getInventory().offhand);
        if (changed) {
            player.getInventory().setChanged();
        }
    }

    public static void cleanup(MinecraftServer server) {
        if (server == null) return;
        ChannelRegistry registry = ChannelRegistry.get(server);
        boolean changed = false;
        java.util.List<ChannelRegistry.ChannelDefinition> copy = new java.util.ArrayList<>(registry.getChannels());
        for (ChannelRegistry.ChannelDefinition definition : copy) {
            String freq = definition.frequency();
            java.util.List<java.util.UUID> membersCopy = new java.util.ArrayList<>(definition.members());
            for (java.util.UUID memberId : membersCopy) {
                ServerPlayer player = server.getPlayerList().getPlayer(memberId);
                if (player == null) {
                    continue;
                }
                if (com.Theus452.walkietalkie.util.ConnectionManager.hasPendingDisconnect(memberId, freq)) {
                    continue;
                }
                if (!hasTunedWalkie(player, freq) && !WalkieBlockRegistry.hasOwnedFrequency(memberId, freq) && !WalkieBlockRegistry.isPlayerConnectedToAnyBlock(memberId, freq)) {
                    registry.removeMember(freq, memberId, server);
                    changed = true;
                }
            }
            ChannelRegistry.ChannelDefinition current = registry.getChannel(freq);
            if (current != null && current.members().isEmpty() && !WalkieBlockRegistry.hasFrequency(freq)) {
                if (com.Theus452.walkietalkie.util.ConnectionManager.hasPendingDisconnectForFrequency(freq)) {
                    continue;
                }
                registry.remove(freq);
                changed = true;
            }
        }
        if (changed) {
            ConnectionManager.syncActiveChannels(server);
        }
    }

    public static boolean isValidFrequency(String frequency) {
        if (frequency == null || frequency.isEmpty() || frequency.length() > 3) {
            return false;
        }
        for (int i = 0; i < frequency.length(); i++) {
            if (!Character.isDigit(frequency.charAt(i))) {
                return false;
            }
        }
        try {
            int value = Integer.parseInt(frequency);
            return value >= 1 && value <= 999;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    public static boolean isValidName(String name) {
        if (name == null || name.length() < 1 || name.length() > 16) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char character = name.charAt(i);
            if (!net.minecraft.SharedConstants.isAllowedChatCharacter(character)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isValidPassword(String password) {
        return password != null && password.length() >= 4 && password.length() <= 15;
    }

    private static String normalizeFrequency(String frequency) {
        if (frequency == null) {
            return "";
        }
        String normalized = frequency.trim();
        int index = 0;
        while (index < normalized.length() - 1 && normalized.charAt(index) == '0') {
            index++;
        }
        return normalized.substring(index);
    }

    private static String normalizeName(String name) {
        if (name == null) {
            return "";
        }
        return name.trim().replaceAll("\\s+", " ");
    }

    private static void grantAccess(ServerPlayer player, String frequency) {
        ChannelRegistry.get(player.server).grantAccess(player.getUUID(), frequency);
    }

    private static boolean hasAccess(ServerPlayer player, String frequency) {
        return ChannelRegistry.get(player.server).hasAccess(player.getUUID(), frequency);
    }

    private static void leaveChannel(ServerPlayer player, String frequency) {
        clearFrequencyFromPlayer(player, frequency);
        revokeAccess(player, frequency);
        ChannelRegistry.get(player.server).removeMember(frequency, player.getUUID(), player.server);
        ConnectionManager.cancelDisconnect(player, frequency);
        Component leaveMessage = Component.literal("[Walkie-Talkie] ").withStyle(ChatFormatting.GREEN)
                .append(Component.translatable("message.walkietalkie.leave.other", player.getDisplayName())
                        .withStyle(ChatFormatting.YELLOW));
        for (ServerPlayer otherPlayer : player.server.getPlayerList().getPlayers()) {
            if (otherPlayer != player && com.Theus452.walkietalkie.util.WalkieMessageHelper.isAudibleOnFrequency(otherPlayer, frequency)) {
                otherPlayer.sendSystemMessage(leaveMessage);
            }
        }
        player.playNotifySound(ModSounds.WALKIE_TALKIE_CHANGE_CHANNEL.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
        ConnectionManager.removeEmptyChannels(player.server);
    }

    private static void tune(ServerPlayer player, InteractionHand hand, String frequency) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof WalkieTalkieItem)) {
            return;
        }
        String oldFrequency = WalkieTalkieItem.getFrequency(stack);
        if (oldFrequency.equals(frequency)) {
            return;
        }
        boolean alreadyOnFrequency = !frequency.isEmpty() && isPlayerOnFrequency(player, frequency);
        boolean keepsOldFrequency = hasOtherWalkieWithFrequency(player, oldFrequency, stack)
                || WalkieBlockRegistry.hasOwnedFrequency(player.getUUID(), oldFrequency)
                || WalkieBlockRegistry.isPlayerConnectedToAnyBlock(player.getUUID(), oldFrequency);
        if (!oldFrequency.isEmpty() && !keepsOldFrequency) {
            ConnectionManager.cancelDisconnect(player, oldFrequency);
            ChannelRegistry.get(player.server).removeMember(oldFrequency, player.getUUID(), player.server);
            Component leaveMessage = Component.literal("[Walkie-Talkie] ").withStyle(ChatFormatting.GREEN)
                    .append(Component.translatable("message.walkietalkie.leave.other", player.getDisplayName())
                            .withStyle(ChatFormatting.YELLOW));
            for (ServerPlayer otherPlayer : player.server.getPlayerList().getPlayers()) {
                if (otherPlayer != player && com.Theus452.walkietalkie.util.WalkieMessageHelper.isAudibleOnFrequency(otherPlayer, oldFrequency)) {
                    otherPlayer.sendSystemMessage(leaveMessage);
                }
            }
        }
        WalkieTalkieItem.setFrequency(stack, frequency);
        player.getInventory().setChanged();
        player.playNotifySound(ModSounds.WALKIE_TALKIE_CHANGE_CHANNEL.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
        if (!frequency.isEmpty()) {
            WalkieBlockRegistry.clearRevocation(player.getUUID(), frequency);
            ChannelRegistry.get(player.server).addMember(frequency, player.getUUID(), player.getDisplayName().getString(), player.server);
            if (!alreadyOnFrequency) {
                player.sendSystemMessage(Component.translatable("message.walkietalkie.join.self", frequency).withStyle(ChatFormatting.GREEN));
                Component joinMessage = Component.literal("[Walkie-Talkie] ").withStyle(ChatFormatting.GREEN)
                        .append(Component.translatable("message.walkietalkie.join.other", player.getDisplayName())
                                .withStyle(ChatFormatting.YELLOW));
                for (ServerPlayer otherPlayer : player.server.getPlayerList().getPlayers()) {
                    if (otherPlayer != player && com.Theus452.walkietalkie.util.WalkieMessageHelper.isAudibleOnFrequency(otherPlayer, frequency)) {
                        otherPlayer.sendSystemMessage(joinMessage);
                    }
                }
            }
        }
        if (!oldFrequency.isEmpty() && !keepsOldFrequency) {
            ConnectionManager.removeEmptyChannels(player.server);
        }
    }

    private static boolean clearFrequencyFromPlayer(ServerPlayer player, String frequency) {
        boolean changed = false;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.getItem() instanceof WalkieTalkieItem && frequency.equals(WalkieTalkieItem.getFrequency(stack))) {
                WalkieTalkieItem.setFrequency(stack, "");
                changed = true;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (stack.getItem() instanceof WalkieTalkieItem && frequency.equals(WalkieTalkieItem.getFrequency(stack))) {
                WalkieTalkieItem.setFrequency(stack, "");
                changed = true;
            }
        }
        if (changed) {
            player.getInventory().setChanged();
        }
        return changed;
    }

    private static boolean sanitizeStacks(ServerPlayer player, Iterable<ItemStack> stacks) {
        boolean changed = false;
        ChannelRegistry registry = ChannelRegistry.get(player.server);
        for (ItemStack stack : stacks) {
            if (!(stack.getItem() instanceof WalkieTalkieItem)) {
                continue;
            }
            String frequency = WalkieTalkieItem.getFrequency(stack);
            if (frequency.isEmpty()) {
                continue;
            }
            if (!isValidFrequency(frequency)) {
                WalkieTalkieItem.setFrequency(stack, "");
                changed = true;
                continue;
            }
            ChannelRegistry.ChannelDefinition definition = registry.getChannel(frequency);
            if (definition == null && !WalkieBlockRegistry.hasFrequency(frequency)) {
                WalkieTalkieItem.setFrequency(stack, "");
                changed = true;
            }
        }
        return changed;
    }

    private static boolean hasOtherWalkieWithFrequency(ServerPlayer player, String frequency, ItemStack excludedStack) {
        if (frequency.isEmpty()) {
            return false;
        }
        for (ItemStack stack : player.getInventory().items) {
            if (stack != excludedStack
                    && stack.getItem() instanceof WalkieTalkieItem
                    && frequency.equals(WalkieTalkieItem.getFrequency(stack))) {
                return true;
            }
        }
        for (ItemStack stack : player.getInventory().offhand) {
            if (stack != excludedStack
                    && stack.getItem() instanceof WalkieTalkieItem
                    && frequency.equals(WalkieTalkieItem.getFrequency(stack))) {
                return true;
            }
        }
        return false;
    }

    private static WalkieTalkieBlockEntity getControllableBlock(
            ServerPlayer player,
            BlockPos pos,
            ChannelActionType actionType,
            long requestId
    ) {
        com.Theus452.walkietalkie.block.WalkieTalkieBlockEntity block = com.Theus452.walkietalkie.util.WalkieSecurity.interactableWalkieBlock(player, pos);
        if (block == null) {
            sendResult(player, false, "", "gui.walkietalkie.error.item", actionType, requestId);
            return null;
        }
        if (!com.Theus452.walkietalkie.util.WalkieSecurity.canControlWalkieBlock(player, block)) {
            sendResult(player, false, "", "message.walkietalkie.block.not_owner", actionType, requestId);
            return null;
        }
        return block;
    }

    private static void tuneBlock(ServerPlayer player, WalkieTalkieBlockEntity block, String frequency, String name) {
        String oldFreq = block.getFrequency();
        if (block.ownerUUID == null) {
            block.setOwnerUUID(player.getUUID());
        }
        block.setFrequency(frequency);
        block.setChannelName(name);
        if (!oldFreq.isEmpty() && !oldFreq.equals(frequency)) {
            if (!hasTunedWalkie(player, oldFreq)
                    && WalkieBlockRegistry.getOwnedBlockCount(player.getUUID(), oldFreq) == 0
                    && !WalkieBlockRegistry.isPlayerConnectedToAnyBlock(player.getUUID(), oldFreq)) {
                ConnectionManager.cancelDisconnect(player, oldFreq);
                ChannelRegistry.get(player.server).removeMember(oldFreq, player.getUUID(), player.server);
            }
            ConnectionManager.removeEmptyChannels(player.server);
        }
    }

    private static void sendResult(
            ServerPlayer player,
            boolean success,
            String frequency,
            String messageKey,
            ChannelActionType actionType,
            long requestId
    ) {
        WalkieNetworkHandler.sendChannelActionResult(
                player,
                success,
                frequency,
                messageKey,
                actionType,
                requestId
        );
    }

    public static void kickPlayerFromFrequency(ServerPlayer kicker, String frequency, String targetPlayerName) {
        ChannelRegistry registry = ChannelRegistry.get(kicker.server);
        ChannelRegistry.ChannelDefinition definition = registry.getChannel(frequency);
        if (definition == null) {
            return;
        }
        if (!definition.owner().equals(kicker.getUUID())) {
            kicker.sendSystemMessage(Component.translatable("gui.walkietalkie.error.kick_denied").withStyle(ChatFormatting.RED));
            return;
        }
        ServerPlayer target = kicker.server.getPlayerList().getPlayerByName(targetPlayerName);
        if (target == null) {
            return;
        }
        boolean changed = clearFrequencyFromPlayer(target, frequency);
        WalkieBlockRegistry.disconnectAllForOwner(kicker.server, target.getUUID(), frequency);
        registry.revokeAccess(target.getUUID(), frequency);
        ConnectionManager.cancelDisconnect(target, frequency);
        registry.removeMember(frequency, target.getUUID(), kicker.server);
        ConnectionManager.removeEmptyChannels(kicker.server);
        kicker.sendSystemMessage(Component.translatable("message.walkietalkie.kicked_other", targetPlayerName));
        if (changed) {
            target.sendSystemMessage(Component.translatable("message.walkietalkie.kicked_self").withStyle(ChatFormatting.RED));
            target.playNotifySound(ModSounds.WALKIE_TALKIE_CHANGE_CHANNEL.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
        }
    }

    public static void renameChannel(MinecraftServer server, ServerPlayer player, String frequency, String newName) {
        ChannelRegistry registry = ChannelRegistry.get(server);
        ChannelRegistry.ChannelDefinition definition = registry.getChannel(frequency);
        if (definition == null) {
            return;
        }
        if (!definition.owner().equals(player.getUUID())) {
            player.sendSystemMessage(Component.translatable("gui.walkietalkie.error.rename_denied").withStyle(ChatFormatting.RED));
            return;
        }
        if (newName.isEmpty() || newName.length() > 16) {
            player.sendSystemMessage(Component.translatable("gui.walkietalkie.error.name").withStyle(ChatFormatting.RED));
            return;
        }
        registry.renameChannel(frequency, newName);
        player.sendSystemMessage(Component.translatable("gui.walkietalkie.settings.rename_success").withStyle(ChatFormatting.GREEN));
        ConnectionManager.syncActiveChannels(server);
    }
}
