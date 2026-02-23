package com.womensafety.eps.data.local

import androidx.room.TypeConverter
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.womensafety.eps.data.model.SafetyStatus

class Converters {
    private val gson = Gson()

    @TypeConverter
    fun fromStringList(value: List<String>): String {
        return gson.toJson(value)
    }

    @TypeConverter
    fun toStringList(value: String): List<String> {
        val listType = object : TypeToken<List<String>>() {}.type
        return gson.fromJson(value, listType)
    }

    @TypeConverter
    fun fromSafetyStatus(status: SafetyStatus): String {
        return status.name
    }

    @TypeConverter
    fun toSafetyStatus(value: String): SafetyStatus {
        return SafetyStatus.valueOf(value)
    }
}
