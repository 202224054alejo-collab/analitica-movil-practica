package com.example.analiticamovilapp.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "historial_mediciones")
data class MedicionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val temperatura: Double,
    val velocidadViento: Double,
    val horaMedicion: String,
    val fechaGuardadoLocal: String
)