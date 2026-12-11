package com.example.analiticamovilapp

import android.graphics.Color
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
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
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

        // Referencias de la Práctica 4.3 y 4.4
        val btnLimpiarHistorial = findViewById<Button>(R.id.btnLimpiarHistorial)
        val lineChartTelemetria = findViewById<LineChart>(R.id.lineChartTelemetria)
        val tvHistorialLocal = findViewById<TextView>(R.id.tvHistorialLocal)

        // 1. Cargar historial previo y gráfica al abrir la app
        actualizarVistaHistorial(medicionDao, tvHistorialLocal, lineChartTelemetria)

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

                        // 2. Refrescar historial y gráfica tras insertar en Room
                        actualizarVistaHistorial(medicionDao, tvHistorialLocal, lineChartTelemetria)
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
                // 3. Refrescar historial y gráfica tras limpiar Room
                actualizarVistaHistorial(medicionDao, tvHistorialLocal, lineChartTelemetria)
                tvEstadoModelo.text = "Estado: Base de datos local vaciada"
            }
        }
    }

    private fun actualizarVistaHistorial(
        dao: MedicionDao,
        tvHistorial: TextView,
        lineChart: LineChart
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
            // Actualizar la visualización gráfica con los mismos datos de SQLite
            renderizarGrafica(listaLocal, lineChart)
        }
    }

    private fun renderizarGrafica(listaLocal: List<MedicionEntity>, lineChart: LineChart) {
        if (listaLocal.isEmpty()) {
            lineChart.clear()
            lineChart.setNoDataText("Sin datos en SQLite para graficar.")
            lineChart.invalidate()
            return
        }

        // Invertir la lista (que viene en orden DESC) para graficar cronológicamente de izquierda a derecha
        val datosCronologicos = listaLocal.reversed()
        val entradasTemperatura = ArrayList<Entry>()
        val entradasViento = ArrayList<Entry>()
        val etiquetasEjeX = ArrayList<String>()

        datosCronologicos.forEachIndexed { indice, medicion ->
            entradasTemperatura.add(Entry(indice.toFloat(), medicion.temperatura.toFloat()))
            entradasViento.add(Entry(indice.toFloat(), medicion.velocidadViento.toFloat()))
            // Extraer únicamente la hora (HH:mm:ss) para evitar saturar el eje X
            val horaCorta = medicion.fechaGuardadoLocal.substringAfter(" ")
            etiquetasEjeX.add(horaCorta)
        }

        // Serie 1: Temperatura (°C)
        val serieTemperatura = LineDataSet(entradasTemperatura, "Temperatura (°C)").apply {
            color = Color.parseColor("#EF4444")
            setCircleColor(Color.parseColor("#B91C1C"))
            lineWidth = 2.5f
            circleRadius = 4f
            valueTextSize = 10f
            mode = LineDataSet.Mode.CUBIC_BEZIER
        }

        // Serie 2: Velocidad del viento (km/h)
        val serieViento = LineDataSet(entradasViento, "Viento (km/h)").apply {
            color = Color.parseColor("#3B82F6")
            setCircleColor(Color.parseColor("#1D4ED8"))
            lineWidth = 2.5f
            circleRadius = 4f
            valueTextSize = 10f
        }

        // Asignar ambas series al gráfico
        lineChart.data = LineData(serieTemperatura, serieViento)

        // Configuración estética y gestos táctiles
        lineChart.xAxis.apply {
            valueFormatter = IndexAxisValueFormatter(etiquetasEjeX)
            position = XAxis.XAxisPosition.BOTTOM
            granularity = 1f
            setDrawGridLines(false)
        }
        lineChart.axisRight.isEnabled = false
        lineChart.description.text = "Historial de Telemetría"
        lineChart.setTouchEnabled(true)
        lineChart.isDragEnabled = true
        lineChart.setScaleEnabled(true)
        lineChart.animateX(500)
        lineChart.invalidate() // Forzar redibujado en pantalla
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