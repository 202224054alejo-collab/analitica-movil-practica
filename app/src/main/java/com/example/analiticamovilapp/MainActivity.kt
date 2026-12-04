package com.example.analiticamovilapp

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.example.analiticamovilapp.database.AppDatabase
import com.example.analiticamovilapp.database.MedicionDao
import com.example.analiticamovilapp.database.MedicionEntity
import com.example.analiticamovilapp.network.RetrofitClient
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(
                systemBars.left + v.paddingLeft,
                systemBars.top + v.paddingTop,
                systemBars.right + v.paddingRight,
                systemBars.bottom + v.paddingBottom
            )
            insets
        }

        // Instancia de la base de datos local (Room)
        val medicionDao = AppDatabase.getDatabase(this).medicionDao()

        // Referencias existentes de la Práctica 4.2
        val tvEstadoModelo = findViewById<TextView>(R.id.tvEstadoModelo)
        val btnSincronizar = findViewById<Button>(R.id.btnSincronizar)
        val progressBar = findViewById<ProgressBar>(R.id.progressBar)
        val tvResultadosApi = findViewById<TextView>(R.id.tvResultadosApi)

        // Nuevas referencias de la Práctica 4.3
        val btnLimpiarHistorial = findViewById<Button>(R.id.btnLimpiarHistorial)
        val tvHistorialLocal = findViewById<TextView>(R.id.tvHistorialLocal)

        // Cargar historial previo al abrir la app
        actualizarVistaHistorial(medicionDao, tvHistorialLocal)

        btnSincronizar.setOnClickListener {
            progressBar.visibility = View.VISIBLE
            btnSincronizar.isEnabled = false
            tvEstadoModelo.text = "Estado: Consultando API REST..."

            Toast.makeText(
                this,
                "Preparando entorno para consumir API...",
                Toast.LENGTH_SHORT
            ).show()

            lifecycleScope.launch {
                try {
                    // 1. Consumo de datos externos (API REST)
                    val respuesta = RetrofitClient.apiService.obtenerTelemetriaClima()
                    if (respuesta.isSuccessful && respuesta.body() != null) {
                        val datos = respuesta.body()!!.climaActual
                        val fechaActual = SimpleDateFormat(
                            "dd/MM/yyyy HH:mm:ss",
                            Locale.getDefault()
                        ).format(Date())

                        // 2. Persistencia en base de datos local (Room / SQLite)
                        val nuevaMedicion = MedicionEntity(
                            temperatura = datos.temperatura,
                            velocidadViento = datos.velocidadViento,
                            horaMedicion = datos.horaMedicion,
                            fechaGuardadoLocal = fechaActual
                        )
                        medicionDao.insertarMedicion(nuevaMedicion)

                        tvEstadoModelo.text = "Estado: Sincronizado y guardado en SQLite"
                        tvResultadosApi.text = """
                            Temperatura actual: ${datos.temperatura} °C
                            Velocidad del viento: ${datos.velocidadViento} km/h
                            Última medición API: ${datos.horaMedicion}
                        """.trimIndent()

                        // Refrescar el historial en pantalla
                        actualizarVistaHistorial(medicionDao, tvHistorialLocal)
                    } else {
                        tvEstadoModelo.text = "Error del servidor: Código ${respuesta.code()}"
                    }
                } catch (e: Exception) {
                    // 3. Respaldo Offline: Si falla la red, recuperar último registro local
                    val respaldoLocal = medicionDao.obtenerHistorial()
                    if (respaldoLocal.isNotEmpty()) {
                        val ultimo = respaldoLocal.first()
                        tvEstadoModelo.text = "Modo Offline: Datos cargados desde SQLite"
                        tvResultadosApi.text = """
                            [CACHÉ LOCAL - Sin conexión a internet]
                            Temperatura registrada: ${ultimo.temperatura} °C
                            Velocidad del viento: ${ultimo.velocidadViento} km/h
                            Guardado el: ${ultimo.fechaGuardadoLocal}
                        """.trimIndent()
                    } else {
                        tvEstadoModelo.text = "Error de conexión (Sin caché local)"
                        tvResultadosApi.text = "No hay datos guardados previamente: ${e.localizedMessage}"
                    }
                } finally {
                    progressBar.visibility = View.GONE
                    btnSincronizar.isEnabled = true
                }
            }
        }

        btnLimpiarHistorial.setOnClickListener {
            lifecycleScope.launch {
                medicionDao.limpiarHistorial()
                actualizarVistaHistorial(medicionDao, tvHistorialLocal)
                tvEstadoModelo.text = "Estado: Base de datos local vaciada"
            }
        }
    }

    private fun actualizarVistaHistorial(
        dao: MedicionDao,
        tvHistorial: TextView
    ) {
        lifecycleScope.launch {
            val listaLocal = dao.obtenerHistorial()
            if (listaLocal.isEmpty()) {
                tvHistorial.text = "Sin registros locales almacenados."
            } else {
                val textoFormateado = listaLocal.joinToString("\n------------------------\n") { item ->
                    "ID #${item.id} | Temp: ${item.temperatura} °C | Viento: ${item.velocidadViento} km/h\nGuardado: ${item.fechaGuardadoLocal}"
                }
                tvHistorial.text = textoFormateado
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Log.d("CICLO_VIDA", "La aplicación entró en primer plano (onStart)")
    }

    override fun onPause() {
        super.onPause()
        Log.d("CICLO_VIDA", "La aplicación pasó a segundo plano (onPause)")
    }
}
