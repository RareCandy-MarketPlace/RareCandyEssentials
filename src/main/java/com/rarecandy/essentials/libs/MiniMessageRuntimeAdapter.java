package com.rarecandy.essentials.libs;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.lang.reflect.Method;

public final class MiniMessageRuntimeAdapter {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static volatile Object miniMessageInstance;
    private static volatile Method deserializeMethod;
    private static volatile Method stripTagsMethod;
    private static volatile Method escapeTagsMethod;
    private static volatile Object legacySerializerInstance;
    private static volatile Method serializeMethod;
    private static volatile ClassLoader boundLoader;

    private MiniMessageRuntimeAdapter() {
    }

    public static synchronized boolean bind(ClassLoader loader) {
        clear();
        if (loader == null) {
            return false;
        }
        try {
            Class<?> mmClass = Class.forName("net.kyori.adventure.text.minimessage.MiniMessage", true, loader);
            Method factory = mmClass.getMethod("miniMessage");
            Object mm = factory.invoke(null);
            Method deser = mmClass.getMethod("deserialize", Object.class);
            Method strip = mmClass.getMethod("stripTags", String.class);
            Method escape = mmClass.getMethod("escapeTags", String.class);

            Class<?> componentClass = Class.forName("net.kyori.adventure.text.Component", true, loader);
            Class<?> legacyClass = Class.forName("net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer", true, loader);
            Class<?> builderInterface = Class.forName("net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer$Builder", true, loader);
            Method builderMethod = legacyClass.getMethod("builder");
            Object builder = builderMethod.invoke(null);
            builderInterface.getMethod("character", char.class).invoke(builder, '&');
            builderInterface.getMethod("hexColors").invoke(builder);
            Object legacySerializer = builderInterface.getMethod("build").invoke(builder);
            Method serialize = legacyClass.getMethod("serialize", componentClass);

            miniMessageInstance = mm;
            deserializeMethod = deser;
            stripTagsMethod = strip;
            escapeTagsMethod = escape;
            legacySerializerInstance = legacySerializer;
            serializeMethod = serialize;
            boundLoader = loader;
            LOGGER.info("[RareCandyEssentials] Bound isolated MiniMessage runtime adapter.");
            return true;
        } catch (Exception ex) {
            LOGGER.warn("[RareCandyEssentials] Could not bind isolated MiniMessage adapter (falling back to built-in ColorUtils): {}",
                    ex.getMessage());
            clear();
            return false;
        }
    }

    public static boolean isAvailable() {
        return miniMessageInstance != null && boundLoader != null;
    }

    public static String toLegacyFormat(String miniMessageText) {
        if (miniMessageText == null || miniMessageText.isEmpty()) {
            return "";
        }
        Object mm = miniMessageInstance;
        Method deser = deserializeMethod;
        Object ser = legacySerializerInstance;
        Method serMethod = serializeMethod;
        if (mm == null || deser == null || ser == null || serMethod == null) {
            return miniMessageText;
        }
        try {
            Object component = deser.invoke(mm, miniMessageText);
            Object result = serMethod.invoke(ser, component);
            return result instanceof String s ? s : miniMessageText;
        } catch (Exception ex) {
            LOGGER.debug("[RareCandyEssentials] MiniMessage conversion failed; returning raw text: {}", ex.getMessage());
            return miniMessageText;
        }
    }

    public static String stripTags(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        Object mm = miniMessageInstance;
        Method strip = stripTagsMethod;
        if (mm == null || strip == null) {
            return input;
        }
        try {
            Object result = strip.invoke(mm, input);
            return result instanceof String s ? s : input;
        } catch (Exception ex) {
            LOGGER.debug("[RareCandyEssentials] MiniMessage stripTags failed: {}", ex.getMessage());
            return input;
        }
    }

    public static String escapeTags(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        Object mm = miniMessageInstance;
        Method escape = escapeTagsMethod;
        if (mm == null || escape == null) {
            return input;
        }
        try {
            Object result = escape.invoke(mm, input);
            return result instanceof String s ? s : input;
        } catch (Exception ex) {
            LOGGER.debug("[RareCandyEssentials] MiniMessage escapeTags failed: {}", ex.getMessage());
            return input;
        }
    }

    public static synchronized void clear() {
        miniMessageInstance = null;
        deserializeMethod = null;
        stripTagsMethod = null;
        escapeTagsMethod = null;
        legacySerializerInstance = null;
        serializeMethod = null;
        boundLoader = null;
    }
}
