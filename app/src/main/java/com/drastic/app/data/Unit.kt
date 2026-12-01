package com.drastic.app.data

/** Selectable measurement unit. Values are expressed relative to centimeters. */
enum class Unit(val label: String, val cmPerUnit: Double) {
    CM("cm", 1.0),
    MM("mm", 0.1),
    M("m", 100.0);

    /** Convert a length expressed in this unit to centimeters. */
    fun toCm(value: Double): Double = value * cmPerUnit

    /** Convert a length expressed in centimeters to this unit. */
    fun fromCm(cm: Double): Double = cm / cmPerUnit
}
