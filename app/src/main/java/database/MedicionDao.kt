package com.example.analiticamovilapp.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface MedicionDao {
    @Insert
    suspend fun insertarMedicion(medicion: MedicionEntity)

    @Query("SELECT * FROM historial_mediciones ORDER BY id DESC")
    suspend fun obtenerHistorial(): List<MedicionEntity>

    @Query("DELETE FROM historial_mediciones")
    suspend fun limpiarHistorial()
}