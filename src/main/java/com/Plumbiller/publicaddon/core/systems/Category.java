package com.Plumbiller.publicaddon.core.systems;

public final class Category {
    public final String name;

    public Category(String name) {
        this.name = name != null ? name : "PlumbillerPublic";
    }

    @Override
    public String toString() {
        return name;
    }
}
