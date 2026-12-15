package net.ccbluex.liquidbounce.features.module.modules.movement.telly.host;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 极小的反射事件总线：原样保留脚本里 private void onXxx(SomeEvent e) 的写法。 */
public final class EventBus {
    private static final Map<Class<?>, List<Method>> CACHE = new ConcurrentHashMap<>();

    private EventBus() { }

    /** 派发一个事件，返回是否有处理器取消它。 */
    public static boolean dispatch(Object target, Object event) {
        boolean cancelled = false;
        for (Method method : CACHE.computeIfAbsent(target.getClass(), EventBus::collect)) {
            Class<?> param = method.getParameterTypes()[0];
            if (!param.isInstance(event)) continue;
            try {
                method.invoke(target, event);
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("Telly event handler failed: " + method.getName(), exception);
            }
            if (event instanceof PacketEvent packetEvent && packetEvent.isCancelled()) cancelled = true;
            if (event instanceof MousePressEvent mouseEvent && mouseEvent.isCancelled()) cancelled = true;
            if (event instanceof KeyPressEvent keyEvent && keyEvent.isCancelled()) cancelled = true;
        }
        return cancelled;
    }

    private static List<Method> collect(Class<?> type) {
        List<Method> methods = new ArrayList<>();
        for (Method method : type.getDeclaredMethods()) {
            if (!method.isAnnotationPresent(EventHandler.class)) continue;
            if (method.getParameterCount() != 1) continue;
            method.setAccessible(true);
            methods.add(method);
        }
        return methods;
    }
}
