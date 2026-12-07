package com.Plumbiller.publicaddon.core.event;

import com.Plumbiller.publicaddon.Main;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public final class EventBus {
    private record ListenerEntry(Object target, Method method, int priority) {
    }

    private final Map<Class<?>, CopyOnWriteArrayList<ListenerEntry>> listeners = new ConcurrentHashMap<>();
    private final Map<Object, List<Class<?>>> subscriberTypes = new ConcurrentHashMap<>();

    public void subscribe(Object obj) {
        if (obj == null)
            return;
        boolean isStatic = obj instanceof Class<?>;
        Class<?> clazz = isStatic ? (Class<?>) obj : obj.getClass();
        Object target = isStatic ? null : obj;

        if (subscriberTypes.containsKey(obj))
            return;

        List<Class<?>> registeredEvents = new ArrayList<>();
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method method : c.getDeclaredMethods()) {
                EventHandler ann = method.getAnnotation(EventHandler.class);
                if (ann == null)
                    continue;
                if (isStatic != Modifier.isStatic(method.getModifiers()))
                    continue;
                if (method.getParameterCount() != 1)
                    continue;

                method.setAccessible(true);
                Class<?> eventType = method.getParameterTypes()[0];
                CopyOnWriteArrayList<ListenerEntry> list = listeners.computeIfAbsent(eventType,
                        k -> new CopyOnWriteArrayList<>());
                list.add(new ListenerEntry(target, method, ann.priority()));
                list.sort(Comparator.comparingInt(ListenerEntry::priority).reversed());
                registeredEvents.add(eventType);
            }
        }
        subscriberTypes.put(obj, registeredEvents);
    }

    public void unsubscribe(Object obj) {
        if (obj == null)
            return;
        List<Class<?>> registered = subscriberTypes.remove(obj);
        if (registered == null)
            return;
        Object target = (obj instanceof Class<?>) ? null : obj;
        Class<?> staticOwner = (obj instanceof Class<?>) ? (Class<?>) obj : null;
        for (Class<?> eventType : registered) {
            CopyOnWriteArrayList<ListenerEntry> list = listeners.get(eventType);
            if (list != null) {
                list.removeIf(e -> target != null
                        ? e.target() == target
                        : (e.target() == null && e.method().getDeclaringClass() == staticOwner));
            }
        }
    }

    public <T> T post(T event) {
        if (event == null)
            return null;
        CopyOnWriteArrayList<ListenerEntry> list = listeners.get(event.getClass());
        if (list == null || list.isEmpty())
            return event;

        Cancellable cancellable = (event instanceof Cancellable c) ? c : null;
        for (ListenerEntry entry : list) {
            try {
                entry.method().invoke(entry.target(), event);
            } catch (Throwable t) {
                Throwable cause = t.getCause() != null ? t.getCause() : t;
                Main.LOG.error("Error dispatching event {} to {}.{}",
                        event.getClass().getSimpleName(),
                        entry.method().getDeclaringClass().getSimpleName(),
                        entry.method().getName(), cause);
            }
            if (cancellable != null && cancellable.isCancelled()) {
                break;
            }
        }
        return event;
    }
}
