package com.spockledorf.wellprovisioned.data.db

import androidx.room.TypeConverter
import java.time.LocalDate

/** Dates are stored as epoch days: sortable and free of any locale format. */
internal class Converters {
    @TypeConverter
    fun localDateToEpochDay(date: LocalDate?): Long? = date?.toEpochDay()

    @TypeConverter
    fun epochDayToLocalDate(epochDay: Long?): LocalDate? = epochDay?.let(LocalDate::ofEpochDay)
}
