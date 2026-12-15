package net.ccbluex.liquidbounce.features.module.modules.movement.telly.host;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;

import java.lang.reflect.Field;

public final class KeybindUtils {
    private static Field keyField;

    private KeybindUtils() { }

    /** KeyMapping 的 key 字段在 26.3 里是 protected，只能反射读。 */
    public static int getKey(KeyMapping mapping) {
        try {
            if (keyField == null) {
                keyField = KeyMapping.class.getDeclaredField("key");
                keyField.setAccessible(true);
            }
            return ((InputConstants.Key) keyField.get(mapping)).getValue();
        } catch (ReflectiveOperationException exception) {
            return -1;
        }
    }

    public static boolean isPressed(KeyMapping mapping) {
        return mapping.isDown();
    }
}
