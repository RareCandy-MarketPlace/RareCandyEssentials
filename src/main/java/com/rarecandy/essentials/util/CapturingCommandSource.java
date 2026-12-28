package com.rarecandy.essentials.util;

import net.minecraft.commands.CommandSource;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

public final class CapturingCommandSource implements CommandSource {

    private final List<String> lines = new ArrayList<>();

    @Override
    public void sendSystemMessage(Component component) {
        if (component == null) {
            return;
        }
        String text = component.getString();
        if (text != null && !text.isBlank()) {
            synchronized (lines) {
                lines.add(text);
            }
        }
    }

    @Override
    public boolean acceptsSuccess() {
        return true;
    }

    @Override
    public boolean acceptsFailure() {
        return true;
    }

    @Override
    public boolean shouldInformAdmins() {
        return false;
    }

    @Override
    public boolean alwaysAccepts() {
        return true;
    }

    public List<String> snapshotLines() {
        synchronized (lines) {
            return List.copyOf(lines);
        }
    }
}
