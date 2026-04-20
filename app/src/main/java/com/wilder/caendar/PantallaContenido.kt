package com.wilder.caendar

import android.Manifest
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wilder.caendar.ui.theme.CaendarTheme
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

private const val TEXTO_FECHA_INICIO = "Fecha inicio"
private const val TEXTO_FECHA_FIN = "Fecha fin"
private const val TEXTO_HORA_INICIO = "Hora inicio"
private const val TEXTO_HORA_FIN = "Hora fin"
private const val TEXTO_SELECCIONA_PROYECTO = "Selecciona proyecto"

private fun fechaATexto(fecha: LocalDate?, textoVacio: String): String {
    if (fecha == null) return textoVacio
    return String.format(
        Locale.getDefault(),
        "%02d/%02d/%04d",
        fecha.dayOfMonth,
        fecha.monthValue,
        fecha.year
    )
}

private fun horaATexto(hora: LocalTime?, textoVacio: String): String {
    if (hora == null) return textoVacio
    return String.format(Locale.getDefault(), "%02d:%02d", hora.hour, hora.minute)
}

private fun localDateToMillis(fecha: LocalDate): Long {
    return fecha
        .atStartOfDay(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()
}

private fun millisToLocalDate(millis: Long): LocalDate {
    return Instant.ofEpochMilli(millis)
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
}

private fun ahoraRedondeadoAlMinuto(): LocalDateTime {
    val ahora = LocalDateTime.now()
    return ahora.withSecond(0).withNano(0)
}

private fun construirResumenWhatsApp(
    proyecto: String,
    eventos: List<Pair<LocalDateTime, LocalDateTime>>
): String {
    val encabezado = buildString {
        append("Resumen ")
        append(proyecto)
        append(":\n")
        append("Fecha | Inicio | Fin | Horas\n")
        append("------------------------------------\n")
    }

    var totalHoras = 0.0

    val detalle = buildString {
        eventos.forEach { (inicio, fin) ->
            val horas = ChronoUnit.MINUTES.between(inicio, fin) / 60.0
            totalHoras += horas
            append(
                String.format(
                    Locale.getDefault(),
                    "%02d/%02d/%04d | %02d:%02d | %02d:%02d | %.2f\n",
                    inicio.dayOfMonth,
                    inicio.monthValue,
                    inicio.year,
                    inicio.hour,
                    inicio.minute,
                    fin.hour,
                    fin.minute,
                    horas
                )
            )
        }
    }

    val pie = String.format(
        Locale.getDefault(),
        "------------------------------------\nTotal | | | %.2f",
        totalHoras
    )

    return encabezado + detalle + pie
}

private fun leerEventosCalendario(
    context: android.content.Context,
    calendarioId: Long,
    proyecto: String,
    inicio: LocalDateTime,
    fin: LocalDateTime
): List<Pair<LocalDateTime, LocalDateTime>> {
    val zoneId = ZoneId.systemDefault()
    val inicioMillis = inicio.atZone(zoneId).toInstant().toEpochMilli()
    val finMillis = fin.atZone(zoneId).toInstant().toEpochMilli()

    val projection = arrayOf(
        CalendarContract.Instances.BEGIN,
        CalendarContract.Instances.END,
        CalendarContract.Instances.TITLE,
        CalendarContract.Instances.CALENDAR_ID
    )

    val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
    android.content.ContentUris.appendId(builder, inicioMillis)
    android.content.ContentUris.appendId(builder, finMillis)

    val eventos = mutableListOf<Pair<LocalDateTime, LocalDateTime>>()

    val cursor = context.contentResolver.query(
        builder.build(),
        projection,
        "${CalendarContract.Instances.CALENDAR_ID} = ?",
        arrayOf(calendarioId.toString()),
        "${CalendarContract.Instances.BEGIN} ASC"
    )

    cursor?.use {
        val beginIndex = it.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
        val endIndex = it.getColumnIndexOrThrow(CalendarContract.Instances.END)
        val titleIndex = it.getColumnIndexOrThrow(CalendarContract.Instances.TITLE)

        while (it.moveToNext()) {
            val titulo = it.getString(titleIndex).orEmpty()
            if (!titulo.contains(proyecto, ignoreCase = true)) continue

            val comienzo = Instant.ofEpochMilli(it.getLong(beginIndex))
                .atZone(zoneId)
                .toLocalDateTime()
            val finEvento = Instant.ofEpochMilli(it.getLong(endIndex))
                .atZone(zoneId)
                .toLocalDateTime()

            eventos += comienzo to finEvento
        }
    }

    return eventos
}

private fun abrirWhatsAppConResumen(
    context: android.content.Context,
    mensaje: String
) {
    val url = "https://wa.me/?text=" + Uri.encode(mensaje)
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}

private fun insertarEventoEnCalendario(
    context: android.content.Context,
    calendarioId: Long,
    proyecto: String,
    inicio: LocalDateTime,
    fin: LocalDateTime
): Long? {
    val valores = ContentValues().apply {
        put(CalendarContract.Events.CALENDAR_ID, calendarioId)
        put(CalendarContract.Events.TITLE, proyecto)
        put(CalendarContract.Events.DTSTART, inicio.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        put(CalendarContract.Events.DTEND, fin.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        put(CalendarContract.Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
        put(
            CalendarContract.Events.DESCRIPTION,
            "Registro de horas creado desde Caendar"
        )
    }

    val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, valores)
    return uri?.lastPathSegment?.toLongOrNull()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaContenido(
    modifier: Modifier = Modifier,
    onConfigClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var proyectos by remember { mutableStateOf(cargarEmpresas(context).toList()) }
    val proyectoPorDefecto = remember(context) {
        val proyectosDisponibles = cargarEmpresas(context)
        val ultimoProyecto = cargarUltimoProyectoSeleccionado(context)
        when {
            ultimoProyecto != null && ultimoProyecto in proyectosDisponibles -> ultimoProyecto
            proyectosDisponibles.isNotEmpty() -> proyectosDisponibles.first()
            else -> TEXTO_SELECCIONA_PROYECTO
        }
    }

    var proyectoSeleccionado by remember { mutableStateOf(proyectoPorDefecto) }
    var expandido by remember { mutableStateOf(false) }

    var fechaInicioSeleccionada by remember { mutableStateOf<LocalDate?>(null) }
    var fechaFinSeleccionada by remember { mutableStateOf<LocalDate?>(null) }
    var horaInicioSeleccionada by remember { mutableStateOf<LocalTime?>(null) }
    var horaFinSeleccionada by remember { mutableStateOf<LocalTime?>(null) }

    var mostrarDatePickerInicio by remember { mutableStateOf(false) }
    var mostrarDatePickerFin by remember { mutableStateOf(false) }
    var mostrarTimePickerInicio by remember { mutableStateOf(false) }
    var mostrarTimePickerFin by remember { mutableStateOf(false) }
    var guardarPendienteTrasPermiso by remember { mutableStateOf(false) }
    var resumenPendienteTrasPermiso by remember { mutableStateOf(false) }

    fun obtenerRangoValidado(): Pair<LocalDateTime, LocalDateTime>? {
        val calendarioConfigurado = cargarCalendarioSeleccionado(context)
        val fechaInicio = fechaInicioSeleccionada
        val fechaFin = fechaFinSeleccionada
        val horaInicio = horaInicioSeleccionada
        val horaFin = horaFinSeleccionada

        if (proyectoSeleccionado == TEXTO_SELECCIONA_PROYECTO) {
            Toast.makeText(context, "Selecciona un proyecto antes de continuar.", Toast.LENGTH_SHORT).show()
            return null
        }

        if (calendarioConfigurado == null) {
            Toast.makeText(context, "Configura primero un calendario de Google.", Toast.LENGTH_SHORT).show()
            return null
        }

        if (fechaInicio == null || fechaFin == null || horaInicio == null || horaFin == null) {
            Toast.makeText(context, "Completa fecha y hora de inicio y fin.", Toast.LENGTH_SHORT).show()
            return null
        }

        val inicio = LocalDateTime.of(fechaInicio, horaInicio)
        val fin = LocalDateTime.of(fechaFin, horaFin)

        if (!fin.isAfter(inicio)) {
            Toast.makeText(context, "La fecha/hora fin debe ser posterior al inicio.", Toast.LENGTH_SHORT).show()
            return null
        }

        return inicio to fin
    }

    fun validarYGuardarEvento() {
        val calendarioConfigurado = cargarCalendarioSeleccionado(context) ?: return
        val rango = obtenerRangoValidado() ?: return
        val (inicio, fin) = rango

        val eventoId = insertarEventoEnCalendario(
            context = context,
            calendarioId = calendarioConfigurado.first,
            proyecto = proyectoSeleccionado,
            inicio = inicio,
            fin = fin
        )

        if (eventoId != null) {
            Toast.makeText(context, "Evento guardado en Google Calendar.", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "No se pudo guardar el evento.", Toast.LENGTH_SHORT).show()
        }
    }

    fun generarResumenWhatsApp() {
        val calendarioConfigurado = cargarCalendarioSeleccionado(context) ?: return
        val rango = obtenerRangoValidado() ?: return
        val (inicio, fin) = rango

        val eventos = leerEventosCalendario(
            context = context,
            calendarioId = calendarioConfigurado.first,
            proyecto = proyectoSeleccionado,
            inicio = inicio,
            fin = fin
        )

        if (eventos.isEmpty()) {
            Toast.makeText(context, "No hay eventos encontrados para ese proyecto en el rango indicado.", Toast.LENGTH_SHORT).show()
            return
        }

        val mensaje = construirResumenWhatsApp(
            proyecto = proyectoSeleccionado,
            eventos = eventos
        )
        abrirWhatsAppConResumen(context, mensaje)
    }

    val lanzadorPermisoEscrituraCalendario = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { concedido ->
        if (concedido && guardarPendienteTrasPermiso) {
            guardarPendienteTrasPermiso = false
            validarYGuardarEvento()
        } else if (!concedido) {
            guardarPendienteTrasPermiso = false
            Toast.makeText(context, "Necesito permiso de calendario para guardar eventos.", Toast.LENGTH_SHORT).show()
        }
    }

    val lanzadorPermisoLecturaCalendario = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { concedido ->
        if (concedido && resumenPendienteTrasPermiso) {
            resumenPendienteTrasPermiso = false
            generarResumenWhatsApp()
        } else if (!concedido) {
            resumenPendienteTrasPermiso = false
            Toast.makeText(context, "Necesito permiso de lectura del calendario para generar el resumen.", Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                proyectos = cargarEmpresas(context).toList()
                if (proyectoSeleccionado !in proyectos) {
                    val ultimoProyecto = cargarUltimoProyectoSeleccionado(context)
                    proyectoSeleccionado = when {
                        ultimoProyecto != null && ultimoProyecto in proyectos -> ultimoProyecto
                        proyectos.isNotEmpty() -> proyectos.first()
                        else -> TEXTO_SELECCIONA_PROYECTO
                    }
                }
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(proyectoSeleccionado) {
        if (proyectoSeleccionado != TEXTO_SELECCIONA_PROYECTO) {
            guardarUltimoProyectoSeleccionado(context, proyectoSeleccionado)
        }
    }

    if (mostrarDatePickerInicio) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = when {
                fechaInicioSeleccionada != null -> localDateToMillis(fechaInicioSeleccionada!!)
                fechaFinSeleccionada != null -> localDateToMillis(fechaFinSeleccionada!!)
                else -> System.currentTimeMillis()
            }
        )

        DatePickerDialog(
            onDismissRequest = { mostrarDatePickerInicio = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val fechaSeleccionada = millisToLocalDate(millis)
                        val hoy = LocalDate.now()

                        fechaInicioSeleccionada = fechaSeleccionada

                        when {
                            fechaSeleccionada.isBefore(hoy) -> {
                                val ahora = ahoraRedondeadoAlMinuto()
                                horaInicioSeleccionada = LocalTime.MIDNIGHT
                                fechaFinSeleccionada = hoy
                                horaFinSeleccionada = ahora.toLocalTime()
                            }

                            fechaSeleccionada.isAfter(hoy) -> {
                                horaInicioSeleccionada = LocalTime.of(9, 0)
                                fechaFinSeleccionada = fechaSeleccionada
                                horaFinSeleccionada = LocalTime.of(14, 0)
                            }

                            else -> {
                                if (fechaFinSeleccionada == null || fechaFinSeleccionada!!.isBefore(fechaSeleccionada)) {
                                    fechaFinSeleccionada = fechaSeleccionada
                                }

                                if (
                                    fechaFinSeleccionada == fechaSeleccionada &&
                                    horaInicioSeleccionada != null &&
                                    horaFinSeleccionada != null &&
                                    horaFinSeleccionada!!.isBefore(horaInicioSeleccionada)
                                ) {
                                    horaFinSeleccionada = horaInicioSeleccionada
                                }
                            }
                        }
                    }
                    mostrarDatePickerInicio = false
                }) {
                    Text("Aceptar")
                }
            },
            dismissButton = {
                TextButton(onClick = { mostrarDatePickerInicio = false }) {
                    Text("Cancelar")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (mostrarDatePickerFin) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = when {
                fechaFinSeleccionada != null -> localDateToMillis(fechaFinSeleccionada!!)
                fechaInicioSeleccionada != null -> localDateToMillis(fechaInicioSeleccionada!!)
                else -> System.currentTimeMillis()
            }
        )

        DatePickerDialog(
            onDismissRequest = { mostrarDatePickerFin = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val fechaSeleccionada = millisToLocalDate(millis)
                        val hoy = LocalDate.now()

                        fechaFinSeleccionada = when {
                            fechaSeleccionada.isAfter(hoy) -> hoy
                            fechaInicioSeleccionada != null && fechaSeleccionada.isBefore(fechaInicioSeleccionada) -> fechaInicioSeleccionada
                            else -> fechaSeleccionada
                        }

                        if (
                            fechaInicioSeleccionada != null &&
                            fechaFinSeleccionada == fechaInicioSeleccionada &&
                            horaInicioSeleccionada != null &&
                            horaFinSeleccionada != null &&
                            horaFinSeleccionada!!.isBefore(horaInicioSeleccionada)
                        ) {
                            horaFinSeleccionada = horaInicioSeleccionada
                        }
                    }
                    mostrarDatePickerFin = false
                }) {
                    Text("Aceptar")
                }
            },
            dismissButton = {
                TextButton(onClick = { mostrarDatePickerFin = false }) {
                    Text("Cancelar")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (mostrarTimePickerInicio) {
        val horaInicial = horaInicioSeleccionada ?: LocalTime.of(9, 0)
        val timePickerState = rememberTimePickerState(
            initialHour = horaInicial.hour,
            initialMinute = horaInicial.minute,
            is24Hour = true
        )

        DatePickerDialog(
            onDismissRequest = { mostrarTimePickerInicio = false },
            confirmButton = {
                TextButton(onClick = {
                    val horaSeleccionada = LocalTime.of(
                        timePickerState.hour,
                        timePickerState.minute
                    )

                    horaInicioSeleccionada = horaSeleccionada

                    if (horaFinSeleccionada == null) {
                        horaFinSeleccionada = horaSeleccionada
                    } else if (
                        fechaInicioSeleccionada != null &&
                        fechaFinSeleccionada == fechaInicioSeleccionada &&
                        horaFinSeleccionada!!.isBefore(horaSeleccionada)
                    ) {
                        horaFinSeleccionada = horaSeleccionada
                    }

                    mostrarTimePickerInicio = false
                }) {
                    Text("Aceptar")
                }
            },
            dismissButton = {
                TextButton(onClick = { mostrarTimePickerInicio = false }) {
                    Text("Cancelar")
                }
            }
        ) {
            TimeInput(state = timePickerState)
        }
    }

    if (mostrarTimePickerFin) {
        val horaInicial = horaFinSeleccionada ?: horaInicioSeleccionada ?: LocalTime.of(9, 0)
        val timePickerState = rememberTimePickerState(
            initialHour = horaInicial.hour,
            initialMinute = horaInicial.minute,
            is24Hour = true
        )

        DatePickerDialog(
            onDismissRequest = { mostrarTimePickerFin = false },
            confirmButton = {
                TextButton(onClick = {
                    val horaSeleccionada = LocalTime.of(
                        timePickerState.hour,
                        timePickerState.minute
                    )

                    horaFinSeleccionada = if (
                        fechaInicioSeleccionada != null &&
                        fechaFinSeleccionada == fechaInicioSeleccionada &&
                        horaInicioSeleccionada != null &&
                        horaSeleccionada.isBefore(horaInicioSeleccionada)
                    ) {
                        horaInicioSeleccionada
                    } else {
                        horaSeleccionada
                    }

                    mostrarTimePickerFin = false
                }) {
                    Text("Aceptar")
                }
            },
            dismissButton = {
                TextButton(onClick = { mostrarTimePickerFin = false }) {
                    Text("Cancelar")
                }
            }
        ) {
            TimeInput(state = timePickerState)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Control de Horas.  PSHP",
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExposedDropdownMenuBox(
                expanded = expandido,
                onExpandedChange = { expandido = !expandido },
                modifier = Modifier.weight(1f)
            ) {
                OutlinedTextField(
                    value = proyectoSeleccionado,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Proyecto") },
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandido)
                    },
                    modifier = Modifier
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        .fillMaxWidth()
                )

                ExposedDropdownMenu(
                    expanded = expandido,
                    onDismissRequest = { expandido = false }
                ) {
                    proyectos.forEach { proyecto ->
                        DropdownMenuItem(
                            text = { Text(proyecto) },
                            onClick = {
                                proyectoSeleccionado = proyecto
                                guardarUltimoProyectoSeleccionado(context, proyecto)
                                expandido = false
                            }
                        )
                    }
                }
            }

            Button(
                onClick = { onConfigClick() },
                modifier = Modifier.padding(top = 8.dp)
            ) {
                Text("⚙")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val interactionSourceInicio = remember { MutableInteractionSource() }
            if (interactionSourceInicio.collectIsPressedAsState().value) {
                mostrarDatePickerInicio = true
            }

            OutlinedTextField(
                value = fechaATexto(fechaInicioSeleccionada, TEXTO_FECHA_INICIO),
                onValueChange = {},
                readOnly = true,
                label = { Text("Fecha inicio") },
                interactionSource = interactionSourceInicio,
                modifier = Modifier.weight(1f)
            )

            val interactionSourceHoraInicio = remember { MutableInteractionSource() }
            if (interactionSourceHoraInicio.collectIsPressedAsState().value) {
                mostrarTimePickerInicio = true
            }

            OutlinedTextField(
                value = horaATexto(horaInicioSeleccionada, TEXTO_HORA_INICIO),
                onValueChange = {},
                readOnly = true,
                label = { Text("Hora inicio") },
                interactionSource = interactionSourceHoraInicio,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val interactionSourceFin = remember { MutableInteractionSource() }
            if (interactionSourceFin.collectIsPressedAsState().value) {
                mostrarDatePickerFin = true
            }

            OutlinedTextField(
                value = fechaATexto(fechaFinSeleccionada, TEXTO_FECHA_FIN),
                onValueChange = {},
                readOnly = true,
                label = { Text("Fecha Fin") },
                interactionSource = interactionSourceFin,
                modifier = Modifier.weight(1f)
            )

            val interactionSourceHoraFin = remember { MutableInteractionSource() }
            if (interactionSourceHoraFin.collectIsPressedAsState().value) {
                mostrarTimePickerFin = true
            }

            OutlinedTextField(
                value = horaATexto(horaFinSeleccionada, TEXTO_HORA_FIN),
                onValueChange = {},
                readOnly = true,
                label = { Text("Hora Fin") },
                interactionSource = interactionSourceHoraFin,
                modifier = Modifier.weight(1f)
            )
        }

        Button(
            onClick = {
                val tienePermisoEscritura = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_CALENDAR
                ) == PackageManager.PERMISSION_GRANTED

                if (tienePermisoEscritura) {
                    validarYGuardarEvento()
                } else {
                    guardarPendienteTrasPermiso = true
                    lanzadorPermisoEscrituraCalendario.launch(Manifest.permission.WRITE_CALENDAR)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Text("Guardar Evento")
        }

        Button(
            onClick = {
                val tienePermisoLectura = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_CALENDAR
                ) == PackageManager.PERMISSION_GRANTED

                if (tienePermisoLectura) {
                    generarResumenWhatsApp()
                } else {
                    resumenPendienteTrasPermiso = true
                    lanzadorPermisoLecturaCalendario.launch(Manifest.permission.READ_CALENDAR)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Text("Ver Resumen")
        }

        Text(
            text = "Lo hice yo",
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center
        )
    }
}

@Preview(showBackground = true)
@Composable
fun PantallaPreview() {
    CaendarTheme {
        PantallaContenido()
    }
}
