package com.garulf.overwatch.settings

import org.junit.Test
import org.junit.Assert.assertEquals

class LocationLabelTest {
    private fun place(name: String, region: String?, country: String?) =
        GeoLocation(name, region, country, latitude = 0.0, longitude = 0.0)

    @Test
    fun fullLabel() {
        assertEquals("Chicago, Illinois, United States", place("Chicago", "Illinois", "United States").displayLabel())
    }

    @Test
    fun nullRegionIsSkipped() {
        assertEquals("Paris, France", place("Paris", null, "France").displayLabel())
    }

    @Test
    fun regionEqualToNameIsSkipped() {
        assertEquals("Berlin, Germany", place("Berlin", "Berlin", "Germany").displayLabel())
    }
}
