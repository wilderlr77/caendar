package com.wilder.caendar

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONException

private const val PREFS_CONFIG = "config"
private const val CLAVE_EMPRESAS = "empresas"
private const val CLAVE_CALENDARIO_ID = "calendario_id"
private const val CLAVE_CALENDARIO_NOMBRE = "calendario_nombre"
private const val CLAVE_ULTIMO_PROYECTO = "ultimo_proyecto"

data class CalendarioGoogle(
    val id: Long,
    val nombreVisible: String,
    val cuenta: String
)

fun guardarEmpresas(context: Context, empresas: List<String>) {
    val prefs = context.getSharedPreferences("config", Context.MODE_PRIVATE)
    val json = JSONArray()
    empresas.forEach { json.put(it) }
    prefs.edit().putString(CLAVE_EMPRESAS, json.toString()).apply()
}

fun cargarEmpresas(context: Context): MutableList<String> {
    val prefs = context.getSharedPreferences(PREFS_CONFIG, Context.MODE_PRIVATE)
    val datos = prefs.getString(CLAVE_EMPRESAS, null)

    if (datos.isNullOrBlank()) {
        return mutableListOf("Singularis", "TSYS", "UBER")
    }

    return try {
        val json = JSONArray(datos)
        MutableList(json.length()) { index -> json.getString(index) }
    } catch (_: JSONException) {
        datos
            .split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toMutableList()
            .ifEmpty { mutableListOf("Singularis", "TSYS", "UBER") }
    }
}

fun guardarCalendarioSeleccionado(context: Context, calendario: CalendarioGoogle?) {
    val prefs = context.getSharedPreferences(PREFS_CONFIG, Context.MODE_PRIVATE)
    prefs.edit()
        .putLong(CLAVE_CALENDARIO_ID, calendario?.id ?: -1L)
        .putString(CLAVE_CALENDARIO_NOMBRE, calendario?.let { "${it.nombreVisible} (${it.cuenta})" } ?: "")
        .apply()
}

fun guardarUltimoProyectoSeleccionado(context: Context, proyecto: String?) {
    val prefs = context.getSharedPreferences(PREFS_CONFIG, Context.MODE_PRIVATE)
    prefs.edit().putString(CLAVE_ULTIMO_PROYECTO, proyecto.orEmpty()).apply()
}

fun cargarUltimoProyectoSeleccionado(context: Context): String? {
    val prefs = context.getSharedPreferences(PREFS_CONFIG, Context.MODE_PRIVATE)
    return prefs.getString(CLAVE_ULTIMO_PROYECTO, null)?.takeIf { it.isNotBlank() }
}

fun cargarCalendarioSeleccionado(context: Context): Pair<Long, String>? {
    val prefs = context.getSharedPreferences(PREFS_CONFIG, Context.MODE_PRIVATE)
    val id = prefs.getLong(CLAVE_CALENDARIO_ID, -1L)
    val nombre = prefs.getString(CLAVE_CALENDARIO_NOMBRE, "").orEmpty()
    return if (id == -1L || nombre.isBlank()) null else id to nombre
}

fun cargarCalendariosGoogle(context: Context): List<CalendarioGoogle> {
    val calendarios = mutableListOf<CalendarioGoogle>()
    val projection = arrayOf(
        CalendarContract.Calendars._ID,
        CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
        CalendarContract.Calendars.ACCOUNT_NAME,
        CalendarContract.Calendars.ACCOUNT_TYPE
    )

    val cursor = context.contentResolver.query(
        CalendarContract.Calendars.CONTENT_URI,
        projection,
        "${CalendarContract.Calendars.ACCOUNT_TYPE} = ?",
        arrayOf("com.google"),
        "${CalendarContract.Calendars.ACCOUNT_NAME} ASC, ${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME} ASC"
    )

    cursor?.use {
        val idIndex = it.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
        val nombreIndex = it.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
        val cuentaIndex = it.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_NAME)

        while (it.moveToNext()) {
            calendarios += CalendarioGoogle(
                id = it.getLong(idIndex),
                nombreVisible = it.getString(nombreIndex),
                cuenta = it.getString(cuentaIndex)
            )
        }
    }

    return calendarios
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaConfiguracion(onBack: () -> Unit) {
    val context = LocalContext.current
    var empresas by remember { mutableStateOf(cargarEmpresas(context)) }
    var nuevoProyecto by remember { mutableStateOf("") }
    var tienePermisoCalendario by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CALENDAR
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var calendariosGoogle by remember { mutableStateOf(emptyList<CalendarioGoogle>()) }
    var calendarioSeleccionadoId by remember { mutableStateOf(cargarCalendarioSeleccionado(context)?.first) }
    var calendarioSeleccionadoNombre by remember {
        mutableStateOf(
            cargarCalendarioSeleccionado(context)?.second ?: "Ninguno seleccionado"
        )
    }
    var desplegarCalendarios by remember { mutableStateOf(false) }
    var mostrarAyudaProyectos by remember { mutableStateOf(false) }
    var mostrarAyudaCalendario by remember { mutableStateOf(false) }

    val lanzadorPermisoCalendario = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { concedido ->
        tienePermisoCalendario = concedido
        if (concedido) {
            calendariosGoogle = cargarCalendariosGoogle(context)
        }
    }

    LaunchedEffect(tienePermisoCalendario) {
        if (tienePermisoCalendario) {
            calendariosGoogle = cargarCalendariosGoogle(context)
        }
    }

    if (mostrarAyudaProyectos) {
        AlertDialog(
            onDismissRequest = { mostrarAyudaProyectos = false },
            confirmButton = {
                TextButton(onClick = { mostrarAyudaProyectos = false }) {
                    Text("Cerrar")
                }
            },
            title = {
                Text("Gestión de proyectos")
            },
            text = {
                Text("Añade, revisa o elimina los proyectos disponibles en la pantalla principal.")
            }
        )
    }

    if (mostrarAyudaCalendario) {
        AlertDialog(
            onDismissRequest = { mostrarAyudaCalendario = false },
            confirmButton = {
                TextButton(onClick = { mostrarAyudaCalendario = false }) {
                    Text("Cerrar")
                }
            },
            title = {
                Text("Google Calendar")
            },
            text = {
                Text("Selecciona el calendario donde más adelante guardaremos y consultaremos eventos.")
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Volver"
                )
            }

            Text(
                text = "Configuración",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Surface(
            modifier = Modifier.weight(1f, fill = true),
            color = Color.Transparent
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Gestión de proyectos",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold
                                )

                                Surface(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .clickable { mostrarAyudaProyectos = true },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 0.dp,
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outline
                                    )
                                ) {
                                    Text(
                                        text = "?",
                                        modifier = Modifier.fillMaxSize(),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = nuevoProyecto,
                                    onValueChange = { nuevoProyecto = it },
                                    label = { Text("Nuevo proyecto") },
                                    modifier = Modifier.weight(1f)
                                )
                                Button(onClick = {
                                    val nombreNormalizado = nuevoProyecto.trim()
                                    val yaExiste = empresas.any { it.equals(nombreNormalizado, ignoreCase = true) }

                                    if (nombreNormalizado.isNotBlank() && !yaExiste) {
                                        empresas = (empresas + nombreNormalizado).toMutableList()
                                        guardarEmpresas(context, empresas)
                                        nuevoProyecto = ""
                                    }
                                }) {
                                    Text("Añadir")
                                }
                            }

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                        shape = MaterialTheme.shapes.medium
                                    ),
                                shape = MaterialTheme.shapes.medium,
                                tonalElevation = 0.dp
                            ) {
                                if (empresas.isEmpty()) {
                                    Text(
                                        text = "Todavía no hay proyectos guardados.",
                                        modifier = Modifier.padding(16.dp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        empresas.forEach { empresa ->
                                            Card(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                                colors = CardDefaults.cardColors(
                                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                                                )
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(empresa)
                                                    IconButton(onClick = {
                                                        empresas = empresas.filter { it != empresa }.toMutableList()
                                                        guardarEmpresas(context, empresas)
                                                    }) {
                                                        Text("✕")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Google Calendar",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold
                                )

                                Surface(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .clickable { mostrarAyudaCalendario = true },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 0.dp,
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outline
                                    )
                                ) {
                                    Text(
                                        text = "?",
                                        modifier = Modifier.fillMaxSize(),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            if (!tienePermisoCalendario) {
                                Text(
                                    text = "Para listar calendarios del dispositivo, la app necesita permiso de lectura del calendario."
                                )
                                Button(
                                    onClick = {
                                        lanzadorPermisoCalendario.launch(Manifest.permission.READ_CALENDAR)
                                    }
                                ) {
                                    Text("Conceder permiso")
                                }
                            } else {
                                ExposedDropdownMenuBox(
                                    expanded = desplegarCalendarios,
                                    onExpandedChange = {
                                        if (calendariosGoogle.isNotEmpty()) {
                                            desplegarCalendarios = !desplegarCalendarios
                                        }
                                    }
                                ) {
                                    OutlinedTextField(
                                        value = calendarioSeleccionadoNombre,
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text("Calendario de Google") },
                                        trailingIcon = {
                                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = desplegarCalendarios)
                                        },
                                        modifier = Modifier
                                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                            .fillMaxWidth()
                                    )

                                    ExposedDropdownMenu(
                                        expanded = desplegarCalendarios,
                                        onDismissRequest = { desplegarCalendarios = false }
                                    ) {
                                        calendariosGoogle.forEach { calendario ->
                                            DropdownMenuItem(
                                                text = { Text("${calendario.nombreVisible} (${calendario.cuenta})") },
                                                onClick = {
                                                    calendarioSeleccionadoId = calendario.id
                                                    calendarioSeleccionadoNombre =
                                                        "${calendario.nombreVisible} (${calendario.cuenta})"
                                                    guardarCalendarioSeleccionado(context, calendario)
                                                    desplegarCalendarios = false
                                                }
                                            )
                                        }
                                    }
                                }

                                if (calendariosGoogle.isEmpty()) {
                                    Text("No se han encontrado calendarios de Google en este dispositivo.")
                                } else if (calendarioSeleccionadoId == null) {
                                    Text(
                                        text = "Selecciona un calendario para dejarlo guardado en la configuración.",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
