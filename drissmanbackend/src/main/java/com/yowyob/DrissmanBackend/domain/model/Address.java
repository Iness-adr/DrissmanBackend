package com.yowyob.DrissmanBackend.domain.model;

/** @param location nul si la position n'est pas connue */
public record Address(String line, String city, String district, GeoPoint location) {

    public record GeoPoint(double latitude, double longitude) {
    }
}
