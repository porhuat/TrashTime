package com.porhuatdev.trashtime

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

private const val MAX_RESULTS = 100
private const val MAX_WALK = 5000
private const val ARRIVED = 20
private const val DOWNLOAD = "https://github.com/porhuat/TrashTime/releases/latest"
private val TruckYellow = Color(0xFFFFC72C)
private val TruckInk = Color(0xFF221A00)
private val WalkBlue = Color(0xFF1F6FE0)

private val DayColors = lightColorScheme(
    primary = Color(0xFF25301F), onPrimary = Color(0xFFFFFDF6),
    background = Color(0xFFFFFDF6), onBackground = Color(0xFF25301F),
    surface = Color(0xFFFFFDF6), onSurface = Color(0xFF25301F),
    surfaceVariant = Color(0xFFE9E2CD), onSurfaceVariant = Color(0xFF5C6A54),
    secondaryContainer = Color(0xFFD8CFB4), surfaceContainer = Color(0xFFF4EFE0),
    surfaceContainerHighest = Color(0xFFE9E2CD), outline = Color(0xFF7C8874), outlineVariant = Color(0xFFD8CFB4)
)
private val NightColors = darkColorScheme(
    primary = Color(0xFFFFC72C), onPrimary = Color(0xFF221A00),
    background = Color(0xFF1F2022), onBackground = Color(0xFFF5F5F3),
    surface = Color(0xFF1F2022), onSurface = Color(0xFFF5F5F3),
    surfaceVariant = Color(0xFF3A3C40), onSurfaceVariant = Color(0xFFB5B7BA),
    secondaryContainer = Color(0xFF3A3C40), surfaceContainer = Color(0xFF2A2C2F),
    surfaceContainerHighest = Color(0xFF3A3C40), outline = Color(0xFF8C8F94), outlineVariant = Color(0xFF3A3C40)
)
// At night all that lies on the map stays white, so that it stands out from the dark map.
private val OnMapColors = lightColorScheme(
    primary = Color(0xFF1F2022), onPrimary = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1F2022),
    surfaceVariant = Color(0xFFECEDEE), onSurfaceVariant = Color(0xFF5B5E63),
    outline = Color(0xFF85888D), outlineVariant = Color(0xFFC9CBCE)
)

class MainActivity : ComponentActivity() {
    private lateinit var map: TruckMap
    private lateinit var me: Me
    private var leftAt = 0L

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Language.apply(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        map = TruckMap(this)
        me = Me(this, map)
        setContent { TrashTimeApp(map, ::switchLanguage) }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) { followTrucks() }
        }
        Timetable.schedule(this)
        lifecycleScope.launch {
            // A new version of the app can have brought a new timetable.
            withContext(Dispatchers.IO) { runCatching { Timetable.follow(this@MainActivity) } }
            delay(5_000)
            if (Timetable.isDue(this@MainActivity)) updateTimetable()
        }
    }

    // Gets newer timetables of the cities that the user sees or has saved. Gives those that changed, or null.
    suspend fun updateTimetable(): Set<String>? {
        val changed = withContext(Dispatchers.IO) {
            runCatching {
                val codes = StopStore.load(this@MainActivity).stops.map { it.city }.toSet() + map.inView
                Timetable.check(this@MainActivity, codes).also { Timetable.follow(this@MainActivity) }
            }.getOrNull()
        }
        if (!changed.isNullOrEmpty()) map.reload()
        return changed
    }

    // Asks for the live trucks of the cities on the screen, each city once a minute.
    // Without an answer, the map moves the trucks by the timetable.
    private suspend fun followTrucks() {
        val asked = mutableMapOf<String, Long>()
        while (true) {
            for (city in map.inView intersect LiveTrucks.cities) {
                val time = System.currentTimeMillis()
                if (time - (asked[city] ?: 0) < 60_000) continue
                asked[city] = time
                val trucks = withContext(Dispatchers.IO) {
                    runCatching { LiveTrucks.load(city) }.getOrNull()
                }
                if (!trucks.isNullOrEmpty()) map.live(city, trucks)
                // The network is often not awake yet right after the app opens. Ask again soon.
                else asked[city] = time - 50_000
            }
            delay(3_000)
        }
    }

    private fun switchLanguage() {
        Language.switch(this)
        Reminders.refresh(this)
        recreate()
    }

    override fun onResume() {
        super.onResume()
        map.view.onResume()
        // After a longer break the map starts fresh, so that no truck is missing or in an old place.
        if (leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > 120_000) map.comeBack()
        me.start()
        Reminders.refresh(this)
    }

    override fun onPause() {
        me.stop()
        map.view.onPause()
        leftAt = SystemClock.elapsedRealtime()
        super.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        map.view.destroy()
    }
}

@Composable
fun TrashTimeApp(map: TruckMap, onLanguage: () -> Unit) {
    val context = LocalContext.current
    var settings by remember { mutableStateOf(StopStore.load(context)) }
    var details by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var about by rememberSaveable { mutableStateOf(false) }
    var sorting by rememberSaveable { mutableStateOf(false) }
    var listing by rememberSaveable { mutableStateOf(false) }
    var whatsNew by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (WhatsNew.isUnread(context)) whatsNew = true }
    // A new timetable can change the saved stops.
    val changed by StopStore.changed
    LaunchedEffect(changed) { settings = StopStore.load(context) }
    val time by produceState(now()) {
        while (true) {
            delay(10_000)
            value = now()
        }
    }
    val night = Night.isNight(time)

    // Every change goes through here: save it, then set the alarm again.
    val change = { new: Settings ->
        settings = new
        StopStore.save(context, new)
        Reminders.refresh(context)
    }
    val toggle = { stop: Stop ->
        val had = settings.stops.any { it.id == stop.id }
        change(
            settings.copy(
                stops = if (had) settings.stops.filter { it.id != stop.id } else settings.stops + stop
            )
        )
    }

    // The data of some stops has no position. Look it up from the address.
    val notFound = stringResource(R.string.place_not_found)
    LaunchedEffect(map.chosen) {
        val stop = map.chosen
        if (stop != null && !stop.hasPlace) {
            val place = withContext(Dispatchers.IO) { Places.find(context, stop) }
            if (place != null) map.place(stop, place.first, place.second)
            else Toast.makeText(context, notFound, Toast.LENGTH_LONG).show()
        }
    }

    // The new widget is on the Home screen, so show it.
    val pinned by TrashWidget.pinned
    LaunchedEffect(pinned) {
        if (pinned > 0) {
            TrashWidget.pinned.value = 0
            context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        }
    }

    // Dark icons in the status bar by day, light ones at night.
    val activity = context as ComponentActivity
    LaunchedEffect(night) {
        val clear = android.graphics.Color.TRANSPARENT
        activity.enableEdgeToEdge(statusBarStyle = SystemBarStyle.auto(clear, clear) { night })
    }

    MaterialTheme(colorScheme = if (night) NightColors else DayColors) {
        // The map stays below the other screens, so it does not have to load again.
        Box(modifier = Modifier.fillMaxSize()) {
            MaterialTheme(colorScheme = if (night) OnMapColors else DayColors) {
                MapScreen(
                    map, settings, time, night, toggle,
                    onSearch = { picking = true },
                    onSort = { sorting = true },
                    onSaved = { listing = true },
                    onDetails = { details = true },
                    onLanguage = onLanguage
                )
            }
            if (details) {
                BackHandler { details = false }
                Page {
                    HomeScreen(
                        settings, time, change,
                        onAdd = { picking = true },
                        onShow = {
                            details = false
                            map.choose(it, move = true)
                        },
                        onAbout = { about = true },
                        onBack = { details = false }
                    )
                }
            }
            if (listing) {
                BackHandler { listing = false }
                Page {
                    SavedScreen(
                        settings, time,
                        onShow = {
                            listing = false
                            map.choose(it, move = true)
                        },
                        onRemove = toggle,
                        onAdd = { picking = true },
                        onBack = { listing = false }
                    )
                }
            }
            if (sorting) {
                BackHandler { sorting = false }
                Page {
                    SortScreen(
                        // The stop tapped on the map, or else the saved stops.
                        stops = map.chosen?.let { listOf(it) } ?: settings.stops,
                        nearest = map.nearest,
                        skipped = if (map.chosen == null) settings.skipped else emptySet(),
                        time = time,
                        onClothes = {
                            sorting = false
                            map.showClothesBins(true)
                        },
                        onBack = { sorting = false }
                    )
                }
            }
            if (about) {
                BackHandler { about = false }
                Page {
                    AboutScreen(
                        cities = (settings.stops.map { it.city } + listOfNotNull(map.nearest?.city)).distinct(),
                        onUpdate = (activity as MainActivity)::updateTimetable,
                        onWhatsNew = { whatsNew = true },
                        onBack = { about = false }
                    )
                }
            }
            if (whatsNew) {
                BackHandler { whatsNew = false }
                Page { WhatsNewScreen(onBack = { whatsNew = false }) }
            }
            if (picking) {
                BackHandler { picking = false }
                Page {
                    PickScreen(
                        chosen = settings.stops,
                        onToggle = toggle,
                        onShow = {
                            picking = false
                            details = false
                            listing = false
                            map.choose(it, move = true)
                        },
                        onBack = { picking = false }
                    )
                }
            }
        }
    }
}

@Composable
fun Page(content: @Composable () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.safeDrawingPadding()) { content() }
    }
}

@Composable
fun MapScreen(
    map: TruckMap,
    settings: Settings,
    time: LocalDateTime,
    night: Boolean,
    onToggle: (Stop) -> Unit,
    onSearch: () -> Unit,
    onSort: () -> Unit,
    onSaved: () -> Unit,
    onDetails: () -> Unit,
    onLanguage: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var top by remember { mutableStateOf(0) }
    var bottom by remember { mutableStateOf(0) }
    val noLocation = stringResource(R.string.no_location)

    val findMe = {
        locate(context) { found ->
            if (found == null) {
                map.guide(false)
                Toast.makeText(context, noLocation, Toast.LENGTH_LONG).show()
            } else {
                map.here(found.latitude, found.longitude)
                if (!map.guiding) map.showMe()
            }
        }
    }
    val askLocation = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it }) {
            findMe()
        } else {
            map.guide(false)
            Toast.makeText(context, noLocation, Toast.LENGTH_LONG).show()
        }
    }
    val askAndFindMe = {
        if (hasLocation(context)) findMe()
        else askLocation.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    // The card can be pulled down, so that the map is free.
    var open by rememberSaveable { mutableStateOf(true) }
    var pulled by remember { mutableStateOf(0f) }
    LaunchedEffect(map.chosen?.id, map.clothesBin) {
        if (map.chosen != null || map.clothesBin != null) open = true
    }
    BackHandler(enabled = map.chosen != null) {
        if (map.guiding) map.guide(false)
        map.choose(null, move = false)
    }

    // The first time, start at the saved stop.
    var started by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!started) settings.stops.firstOrNull()?.let { map.startAt(it) }
        started = true
    }
    // The page measures in dp, Android in pixels. 56 dp is the button above the card.
    LaunchedEffect(settings.stops, night, top, bottom) {
        val dp = { pixels: Int -> (pixels / density.density).toInt() }
        map.set(Language.isChinese(context), night, settings.stops, dp(top), dp(bottom) - 56)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(factory = { map.view }, modifier = Modifier.fillMaxSize())

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .onSizeChanged { top = it.height }
                .statusBarsPadding()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FloatingButton(stringResource(R.string.search_stop), Modifier.weight(1f), onSearch)
                LanguageButton(Language.isChinese(context), onLanguage)
            }
            if (settings.stops.isNotEmpty()) {
                FloatingButton(stringResource(R.string.saved_button, settings.stops.size), Modifier, onSaved)
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { bottom = it.height }
                .navigationBarsPadding()
                .padding(12.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val newer = remember(time.hour) { Timetable.newerApp(context) }
            if (newer != null) {
                FloatingButton(stringResource(R.string.new_version, newer), Modifier) { openLink(context, DOWNLOAD) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FloatingButton(stringResource(R.string.sort_button), Modifier, onSort)
                FloatingButton(stringResource(R.string.my_place), Modifier, askAndFindMe)
            }
            Surface(
                shape = RoundedCornerShape(24.dp),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, pulled.roundToInt()) }
                    .draggable(
                        state = rememberDraggableState { step ->
                            pulled = (pulled + step).coerceAtLeast(if (open) 0f else -40 * density.density)
                        },
                        orientation = Orientation.Vertical,
                        onDragStopped = { speed ->
                            if (pulled > 50 * density.density || speed > 1500) open = false
                            else if (pulled < -20 * density.density || speed < -1500) open = true
                            pulled = 0f
                        }
                    )
            ) {
                Column {
                    val bin = map.clothesBin
                    CardHandle(open) { open = !open }
                    if (!open) {
                        SmallCard(map, settings, time) { open = true }
                    } else if (bin != null) {
                        BinCard(
                            bin, map,
                            onGuide = {
                                map.guide(true)
                                askAndFindMe()
                            }
                        )
                    } else StopCard(
                        map, settings, time, onToggle, onDetails,
                        onGuide = { stop ->
                            if (map.chosen?.id != stop.id) map.choose(stop, move = false)
                            map.guide(true)
                            askAndFindMe()
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun FloatingButton(text: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 4.dp,
        modifier = modifier
    ) {
        Text(
            text, fontWeight = FontWeight.Bold, maxLines = 1,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        )
    }
}

// Shows both languages. The one in use is filled.
@Composable
fun LanguageButton(chinese: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp), shadowElevation = 4.dp) {
        Row(modifier = Modifier.padding(6.dp)) {
            LanguageName("中", chinese)
            LanguageName("EN", !chinese)
        }
    }
}

@Composable
fun LanguageName(text: String, selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    Text(
        text, fontWeight = FontWeight.Bold,
        color = if (selected) colors.onPrimary else colors.onSurfaceVariant,
        modifier = Modifier
            .background(
                if (selected) colors.primary else Color.Transparent, RoundedCornerShape(11.dp)
            )
            .padding(horizontal = 11.dp, vertical = 8.dp)
    )
}

// The short line at the top of the card. Pull it or tap it to hide the card or bring it back.
@Composable
fun CardHandle(open: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                onClickLabel = stringResource(if (open) R.string.hide_card else R.string.show_card),
                onClick = onClick
            )
            .padding(vertical = 10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = 5.dp)
                .background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(3.dp))
        )
    }
}

// What is left of the card when it is hidden: one line.
@Composable
fun SmallCard(map: TruckMap, settings: Settings, time: LocalDateTime, onOpen: () -> Unit) {
    val context = LocalContext.current
    val bin = map.clothesBin
    val walk = map.walk
    val next = nextPickup(map.chosen, settings, time)
    Text(
        when {
            map.guiding && walk != null -> wayText(walk)
            bin != null -> bin.address
            next != null -> dayText(context, next.date) + " " + clock(next.stop.start) + "  " + next.stop.name
            else -> stringResource(R.string.tap_time)
        },
        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 20.dp, end = 20.dp, bottom = 16.dp)
    )
}

@Composable
fun nextPickup(chosen: Stop?, settings: Settings, time: LocalDateTime): Pickup? = remember(chosen, settings, time) {
    if (chosen != null) Schedule.upcoming(listOf(chosen), time, emptySet()).firstOrNull()
    else Schedule.upcoming(settings.stops, time, settings.skipped).firstOrNull()
}

// Shows the stop tapped on the map, or else the next pickup of the saved stops.
@Composable
fun StopCard(
    map: TruckMap,
    settings: Settings,
    time: LocalDateTime,
    onToggle: (Stop) -> Unit,
    onDetails: () -> Unit,
    onGuide: (Stop) -> Unit
) {
    val context = LocalContext.current
    val chosen = map.chosen
    val next = nextPickup(chosen, settings, time)
    Column(
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (next == null) {
            Text(stringResource(R.string.tap_time))
        } else {
            val minutes = Duration.between(time, next.startAt).toMinutes().toInt()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    clock(next.stop.start), modifier = Modifier.weight(1f),
                    fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight.Black
                )
                Text(
                    when {
                        next.startAt <= time -> stringResource(R.string.due_now)
                        minutes < 60 -> stringResource(R.string.in_minutes, minutes + 1)
                        else -> dayText(context, next.date)
                    },
                    color = TruckInk, fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .background(TruckYellow, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            Text(next.stop.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                wasteText(context, next.stop, next.date),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (next.stop.car.isNotEmpty()) {
                Text(
                    stringResource(R.string.plate, next.stop.car),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            missingText(context, next.stop)?.let {
                Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (map.position(next.stop) != null) {
                val walk = if (chosen != null) map.walk else null
                WayRow(
                    walk, map.guiding,
                    onGo = { if (map.guiding) map.guide(false) else onGuide(next.stop) }
                )
            }
        }
        Row(
            modifier = Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val had = chosen != null && settings.stops.any { it.id == chosen.id }
            if (chosen != null && !had) {
                Button(onClick = { onToggle(chosen) }) {
                    Text(stringResource(R.string.save_stop))
                }
            }
            OutlinedButton(onClick = onDetails) { Text(stringResource(R.string.settings)) }
            if (chosen != null && had) {
                TextButton(onClick = { onToggle(chosen) }) { Text(stringResource(R.string.remove)) }
            }
        }
    }
}

// The chosen bin for old clothes.
@Composable
fun BinCard(bin: ClothesBin, map: TruckMap, onGuide: () -> Unit) {
    BackHandler { map.showClothesBins(false) }
    Column(
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            stringResource(R.string.clothes_bin),
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold
        )
        Text(bin.district + " " + bin.address, fontSize = 20.sp, fontWeight = FontWeight.Black)
        Text(bin.owner, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (bin.isRough) Text(stringResource(R.string.bin_rough), fontSize = 13.sp)
        WayRow(map.walk, map.guiding) { if (map.guiding) map.guide(false) else onGuide() }
        OutlinedButton(onClick = { map.showClothesBins(false) }) {
            Text(stringResource(R.string.close_bins))
        }
    }
}

// How far the stop is, and a button that shows the way there.
@Composable
fun WayRow(walk: Walk?, guiding: Boolean, onGo: () -> Unit) {
    Row(modifier = Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (walk == null) stringResource(R.string.on_foot) else wayText(walk),
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        if (walk == null || walk.meters < MAX_WALK) {
            Button(
                onClick = onGo,
                colors = ButtonDefaults.buttonColors(containerColor = WalkBlue, contentColor = Color.White)
            ) {
                Text(stringResource(if (guiding) R.string.stop_guide else R.string.take_me))
            }
        }
    }
}

@Composable
fun wayText(walk: Walk): String {
    if (walk.meters < ARRIVED) return stringResource(R.string.arrived)
    val far = if (walk.meters < 1000) stringResource(R.string.meters, walk.meters / 10 * 10)
    else stringResource(R.string.kilometers, walk.meters / 1000f)
    // About 75 meters a minute.
    return if (walk.streets) stringResource(R.string.walk, walk.meters / 75 + 1, far)
    else stringResource(R.string.straight, far)
}

@Composable
fun HomeScreen(
    settings: Settings,
    time: LocalDateTime,
    onChange: (Settings) -> Unit,
    onAdd: () -> Unit,
    onShow: (Stop) -> Unit,
    onAbout: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val upcoming = remember(settings, time) {
        Schedule.upcoming(settings.stops, time, settings.skipped)
    }
    val next = upcoming.firstOrNull()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.show_map)) }
        NewsCard()

        if (next == null) {
            Text(stringResource(R.string.choose_stop_hint))
        } else {
            NextCard(next) { onChange(settings.copy(skipped = settings.skipped + next.date)) }
        }

        settings.skipped.sorted().forEach { date ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.skipped, dayText(context, date)),
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { onChange(settings.copy(skipped = settings.skipped - date)) }) {
                    Text(stringResource(R.string.undo))
                }
            }
        }

        if (settings.stops.isNotEmpty()) {
            ReminderSettings(settings, onChange)
            NextDays(upcoming, time)
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (settings.stops.isNotEmpty()) SectionTitle(stringResource(R.string.my_stops))
            settings.stops.sortedBy { it.start }.forEach { stop ->
                StopRow(
                    stop, distance = null, action = stringResource(R.string.remove), onShow = { onShow(stop) }
                ) {
                    onChange(settings.copy(stops = settings.stops.filter { it.id != stop.id }))
                }
            }
            Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.add_stop))
            }
            if (settings.stops.isNotEmpty()) {
                OutlinedButton(
                    onClick = { TrashWidget.pin(context) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.add_widget))
                }
            }
        }

        TextButton(onClick = onAbout, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.about))
        }
    }
}

// All saved stops, the next truck first.
@Composable
fun SavedScreen(
    settings: Settings,
    time: LocalDateTime,
    onShow: (Stop) -> Unit,
    onRemove: (Stop) -> Unit,
    onAdd: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val next = remember(settings, time) {
        Schedule.upcoming(settings.stops, time, settings.skipped).distinctBy { it.stop.id }
    }
    val rest = settings.stops.filter { stop -> next.none { it.stop.id == stop.id } }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.show_map)) }
        SectionTitle(stringResource(R.string.my_stops))
        Text(
            stringResource(if (settings.stops.isEmpty()) R.string.choose_stop_hint else R.string.saved_hint),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        next.forEach { pickup ->
            StopRow(
                pickup.stop, distance = null, action = stringResource(R.string.remove),
                day = dayText(context, pickup.date), onShow = { onShow(pickup.stop) }
            ) { onRemove(pickup.stop) }
            HorizontalDivider()
        }
        rest.forEach { stop ->
            StopRow(
                stop, distance = null, action = stringResource(R.string.remove), onShow = { onShow(stop) }
            ) { onRemove(stop) }
        }
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.add_stop))
        }
    }
}

// Type a thing, and see where it goes and when the truck takes it.
@Composable
fun SortScreen(
    stops: List<Stop>, nearest: Stop?, skipped: Set<LocalDate>, time: LocalDateTime,
    onClothes: () -> Unit, onBack: () -> Unit
) {
    // Without a stop of the user, take the nearest one.
    val used = stops.ifEmpty { listOfNotNull(nearest) }
    var pickedCity by rememberSaveable { mutableStateOf("T") }
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val all by produceState(emptyList<Item>()) {
        value = withContext(Dispatchers.IO) { Items.load(context) }
    }
    val found = remember(all, query) { Items.search(all, query) }
    val unknown = found.isEmpty() && all.isNotEmpty()
    val days = remember(used, skipped, time) {
        Bin.entries.associateWith { Items.nextDay(it, used, time, skipped) }
    }
    val city = used.firstOrNull()?.city ?: pickedCity
    val cityName = CITIES.firstOrNull { it.first == city }?.second

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 20.dp)
    ) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.show_map)) }
        Text(
            stringResource(R.string.sort_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            when {
                used.isEmpty() || cityName == null -> stringResource(R.string.sort_no_stop)
                stops.isEmpty() ->
                    stringResource(R.string.sort_near, stringResource(cityName), used.first().name)
                else -> stringResource(R.string.sort_for, stringResource(cityName), used.first().name)
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (used.isEmpty()) {
            ChoiceMenu(
                CITIES.map { (code, name) -> code to stringResource(name) }, pickedCity, Modifier
            ) { pickedCity = it }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text(stringResource(R.string.sort_search)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
        )
        // Without a search, the groups are the way through the list.
        val searching = query.isNotBlank()
        val groups = remember(all, city) { Items.groups(all, city) }
        var open by rememberSaveable { mutableStateOf(-1) }
        if (!searching) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChoiceButton(stringResource(R.string.all_groups), open == -1, Modifier) { open = -1 }
                groups.forEachIndexed { index, (group, _) ->
                    ChoiceButton(stringResource(group.label()), open == index, Modifier) { open = index }
                }
            }
        }
        val phone = PHONES[city]
        val call = @Composable {
            if (phone != null && cityName != null) CallRow(stringResource(cityName), phone, city == "T")
        }
        LazyColumn(modifier = Modifier.weight(1f)) {
            // First in the list, but below what was found in a search.
            if (!searching) item { call() }
            if (unknown) {
                item {
                    Text(
                        stringResource(R.string.sort_nothing, query.trim()),
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                }
            }
            if (searching) {
                items(if (unknown) Items.kinds(all, query) else found) { item ->
                    ItemRow(item, item.groupIn(city), city, days[item.binIn(city)])
                    if (item.material == Material.CLOTHES && city == "T") ClothesButton(onClothes)
                    HorizontalDivider()
                }
            } else {
                groups.filterIndexed { index, _ -> open == -1 || open == index }.forEach { (group, things) ->
                    item {
                        GroupTitle(group)
                        // Only Taipei has given out a list with positions.
                        if (group.material == Material.CLOTHES && city == "T") ClothesButton(onClothes)
                    }
                    items(things) { item ->
                        ItemRow(item, group, city, days[item.binIn(city)])
                        HorizontalDivider()
                    }
                }
            }
            if (searching) item { call() }
            item {
                Text(
                    stringResource(R.string.sort_source),
                    modifier = Modifier.padding(vertical = 16.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// Opens the phone app with the number. The user still has to press call.
@Composable
fun CallRow(cityName: String, phone: String, taipei: Boolean) {
    val context = LocalContext.current
    Row(modifier = Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(stringResource(R.string.call_title, cityName), fontWeight = FontWeight.Bold)
            Text(
                stringResource(if (taipei) R.string.call_taipei else R.string.call_text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        OutlinedButton(
            onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))) }
            }
        ) {
            Text(phone)
        }
    }
}

@Composable
fun ClothesButton(onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.padding(vertical = 8.dp)) {
        Text(stringResource(R.string.find_clothes_bin))
    }
}

@Composable
fun GroupTitle(group: Group) {
    Column(modifier = Modifier.padding(top = 24.dp, bottom = 4.dp)) {
        Text(
            stringResource(group.label()),
            fontSize = 22.sp, fontWeight = FontWeight.Black
        )
        Text(stringResource(group.how()), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ItemRow(item: Item, group: Group, city: String?, next: Pickup?) {
    val context = LocalContext.current
    val chinese = Language.isChinese(context)
    val tip = if (chinese) item.chineseTip else item.englishTip
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (chinese) item.chinese else item.english,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                fontSize = 18.sp, fontWeight = FontWeight.Bold
            )
            GroupLabel(group)
        }
        if (tip.isNotEmpty()) Text(tip)
        if (next != null) {
            val day = stringResource(R.string.sort_next, dayText(context, next.date), clock(next.stop.start))
            // Only Taipei takes flat and solid recycling on different days.
            val kind = when (item.binIn(city)) {
                Bin.FLAT -> if (city == "T") R.string.bin_flat else null
                Bin.SOLID -> if (city == "T") R.string.bin_solid else null
                else -> null
            }
            Text(
                if (kind == null) day else day + " · " + stringResource(kind),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun GroupLabel(group: Group) {
    val name = stringResource(group.label())
    Text(
        if (group.material == null) name else stringResource(R.string.recycling_of, name),
        color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier
            .background(group.color(), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

private fun Group.color(): Color = when (material) {
    Material.PAPER -> Color(0xFF1F6FE0)
    Material.PAPER_CONTAINER -> Color(0xFF00798C)
    Material.PLASTIC -> Color(0xFF17803D)
    Material.BAG -> Color(0xFF4F7A00)
    Material.GLASS -> Color(0xFF0B7A6F)
    Material.METAL -> Color(0xFF6B5B95)
    Material.FOAM -> Color(0xFFB0457B)
    Material.CLOTHES -> Color(0xFFB2541A)
    Material.ELECTRIC -> Color(0xFF3F51B5)
    null -> when (bin) {
        Bin.GARBAGE -> Color(0xFF6A7178)
        Bin.FOOD -> Color(0xFF9A6500)
        Bin.CREW -> Color(0xFF8A4FC5)
        Bin.NOT_ON_TRUCK -> Color(0xFFC0362C)
        else -> Color(0xFF17803D)
    }
}

// Says which saved stops have a new time, until the user has read it.
@Composable
fun NewsCard() {
    val context = LocalContext.current
    val changed by StopStore.changed
    var news by remember(changed) { mutableStateOf(Timetable.news(context)) }
    if (news.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(28.dp))
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SectionTitle(stringResource(R.string.stops_changed))
        news.forEach { Text(it) }
        Button(
            onClick = {
                Timetable.newsRead(context)
                news = emptyList()
            }
        ) {
            Text(stringResource(R.string.got_it))
        }
    }
}

@Composable
fun WhatsNewScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val releases = remember { WhatsNew.load(context) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
        Text(
            stringResource(R.string.whats_new),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        releases.forEach { release ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(R.string.version, release.version),
                    fontSize = 22.sp, fontWeight = FontWeight.Black
                )
                Text(release.date, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ChangeList(stringResource(R.string.added), release.added)
                ChangeList(stringResource(R.string.fixed), release.fixed)
            }
        }
    }
}

@Composable
fun ChangeList(title: String, lines: List<String>) {
    if (lines.isEmpty()) return
    Text(title, modifier = Modifier.padding(top = 6.dp), fontWeight = FontWeight.Bold)
    lines.forEach { line ->
        Row {
            Text("•", modifier = Modifier.width(20.dp))
            Text(line, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun AboutScreen(
    cities: List<String>, onUpdate: suspend () -> Set<String>?, onWhatsNew: () -> Unit, onBack: () -> Unit
) {
    val context = LocalContext.current
    val version = remember { appVersion(context) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf("") }
    val upToDate = stringResource(R.string.up_to_date)
    val updated = stringResource(R.string.updated)
    val noAnswer = stringResource(R.string.no_answer)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(stringResource(R.string.version, version))
            // Read again after each check.
            val newer = remember(answer) { Timetable.newerApp(context) }
            if (newer != null) {
                Button(onClick = { openLink(context, DOWNLOAD) }) {
                    Text(stringResource(R.string.new_version, newer))
                }
            }
            OutlinedButton(onClick = onWhatsNew) { Text(stringResource(R.string.whats_new)) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(stringResource(R.string.timetable))
            val dates = remember(cities, answer) { cities.map { it to Timetable.date(context, it) } }
            dates.forEach { (code, date) ->
                Text(stringResource(R.string.timetable_date, stringResource(CITIES.first { it.first == code }.second), date))
            }
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    answer = ""
                    scope.launch {
                        val changed = onUpdate()
                        answer = when {
                            changed == null -> noAnswer
                            changed.isEmpty() -> upToDate
                            else -> updated
                        }
                        busy = false
                    }
                }
            ) {
                Text(stringResource(if (busy) R.string.checking else R.string.check_now))
            }
            if (answer.isNotEmpty()) Text(answer)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(stringResource(R.string.developer))
            Text(stringResource(R.string.developer_text))
            OutlinedButton(onClick = { openLink(context, "https://porhuat.github.io") }) {
                Text("porhuat.github.io")
            }
            OutlinedButton(
                onClick = { openLink(context, "https://github.com/porhuat/TrashTime") }
            ) {
                Text("GitHub")
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(stringResource(R.string.license))
            Text(stringResource(R.string.license_text))
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(stringResource(R.string.data))
            Text(stringResource(R.string.source))
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
fun NextCard(next: Pickup, onSkip: () -> Unit) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(TruckYellow, RoundedCornerShape(28.dp))
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            stringResource(R.string.next_pickup) + " · " + dayText(context, next.date),
            color = TruckInk, fontWeight = FontWeight.Bold
        )
        Text(
            clock(next.stop.start),
            color = TruckInk, fontSize = 64.sp, lineHeight = 68.sp, fontWeight = FontWeight.Bold
        )
        next.stop.wasteOn(next.date).forEach {
            Text(it.label(context), color = TruckInk, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Text(next.stop.name, color = TruckInk)
        if (next.stop.note.length > 1) Text(next.stop.note, color = TruckInk, fontSize = 13.sp)
        missingText(context, next.stop)?.let { Text(it, color = TruckInk, fontSize = 13.sp) }
        TextButton(onClick = onSkip) {
            Text(stringResource(R.string.skip_day), color = TruckInk)
        }
    }
}

@Composable
fun ReminderSettings(settings: Settings, onChange: (Settings) -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(canNotify(context)) }
    val askNotify = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { allowed = it }
    // The slider moves freely. The value is saved when the finger lifts.
    var lead by remember(settings.lead) { mutableStateOf(settings.lead.toFloat()) }
    val minutes = lead.roundToInt()

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                SectionTitle(stringResource(R.string.reminder))
                Text(
                    if (minutes == 0) stringResource(R.string.remind_on_time)
                    else stringResource(R.string.remind_before, minutes)
                )
            }
            Switch(
                checked = settings.remind,
                onCheckedChange = { onChange(settings.copy(remind = it)) }
            )
        }
        Slider(
            value = lead,
            onValueChange = { lead = it },
            onValueChangeFinished = { onChange(settings.copy(lead = lead.roundToInt())) },
            valueRange = 0f..60f,
            steps = 11,
            enabled = settings.remind
        )
        if (settings.remind && !allowed) {
            Button(
                onClick = {
                    if (Build.VERSION.SDK_INT >= 33) {
                        askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.allow_notifications))
            }
        }
    }
}

@Composable
fun NextDays(upcoming: List<Pickup>, time: LocalDateTime) {
    val context = LocalContext.current
    val lastDay = time.toLocalDate().plusDays(6)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(stringResource(R.string.next_days))
        upcoming.filter { it.date <= lastDay }.forEach { pickup ->
            Row {
                Text(
                    dayText(context, pickup.date),
                    modifier = Modifier.width(96.dp), fontWeight = FontWeight.Bold
                )
                Column {
                    Text(clock(pickup.stop.start), fontWeight = FontWeight.Bold)
                    Text(
                        wasteText(context, pickup.stop, pickup.date),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

@Composable
fun StopRow(
    stop: Stop,
    distance: Int?,
    action: String,
    day: String? = null,
    onShow: (() -> Unit)? = null,
    onAction: () -> Unit
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(enabled = onShow != null) { onShow?.invoke() }
        ) {
            Text(
                clock(stop.start) + "  " + (day ?: weekdaysText(context, stop.days)),
                fontWeight = FontWeight.Bold
            )
            Text(stop.name)
            val place = stop.district + " " + stop.village +
                if (day == null) "" else " · " + weekdaysText(context, stop.days)
            Text(
                if (distance == null) place
                else place + " · " + stringResource(R.string.meters, distance),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
fun PickScreen(
    chosen: List<Stop>,
    onToggle: (Stop) -> Unit,
    onShow: (Stop) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var city by rememberSaveable { mutableStateOf(chosen.lastOrNull()?.city ?: "T") }
    var district by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var here by remember { mutableStateOf<Location?>(null) }
    val noLocation = stringResource(R.string.no_location)

    val findMe = {
        locate(context) { found ->
            if (found == null) {
                Toast.makeText(context, noLocation, Toast.LENGTH_LONG).show()
            } else {
                here = found
            }
        }
    }
    val askLocation = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it }) findMe()
        else Toast.makeText(context, noLocation, Toast.LENGTH_LONG).show()
    }

    // Near me looks at all cities around. Without it, the city and district filter the list.
    val all by produceState<List<Stop>?>(null, city, here) {
        val place = here
        value = null
        value = withContext(Dispatchers.IO) {
            if (place == null) StopStore.city(context, city)
            else StopStore.around(context, place.latitude, place.longitude)
        }
    }
    val found by produceState<List<Pair<Stop, Int?>>?>(null, all, district, query) {
        val stops = all ?: return@produceState
        val place = here
        value = withContext(Dispatchers.Default) {
            SameText.load(context)
            val words = SameText.of(query.trim())
            val matching = stops.asSequence()
                .filter { place != null || district.isEmpty() || it.district == district }
                .filter {
                    words.isEmpty() || SameText.of(it.name + it.village).contains(words)
                }
            if (place == null) {
                matching.take(MAX_RESULTS).map { Pair(it, null as Int?) }.toList()
            } else {
                matching.filter { it.hasPlace }.map { Pair(it, metersBetween(place, it) as Int?) }
                    .sortedWith(compareBy({ it.second }, { it.first.start }))
                    .take(MAX_RESULTS).toList()
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 20.dp)
    ) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
        Text(
            stringResource(R.string.choose_stop),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val gap = Modifier.weight(1f)
            ChoiceButton(stringResource(R.string.near_me), here != null, gap) {
                if (here != null) here = null
                else if (hasLocation(context)) findMe()
                else askLocation.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
            if (here == null) {
                val cities = CITIES.map { (code, name) -> code to stringResource(name) }
                ChoiceMenu(cities, city, gap) {
                    city = it
                    district = ""
                }
                val everywhere = stringResource(R.string.all_districts)
                val districts = remember(all, city, everywhere) {
                    listOf("" to everywhere) + all.orEmpty().map { it.district }.distinct().sorted().map { it to it }
                }
                ChoiceMenu(districts, district, gap) { district = it }
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text(stringResource(R.string.search)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
        )

        val list = found
        when {
            list == null -> Text(stringResource(R.string.loading))
            list.isEmpty() -> Text(stringResource(R.string.no_result))
            else -> LazyColumn(modifier = Modifier.weight(1f)) {
                items(list) { (stop, distance) ->
                    val had = chosen.any { it.id == stop.id }
                    StopRow(
                        stop, distance,
                        stringResource(if (had) R.string.remove else R.string.add),
                        onShow = { onShow(stop) }
                    ) { onToggle(stop) }
                    HorizontalDivider()
                }
                if (list.size == MAX_RESULTS) {
                    item {
                        Text(
                            stringResource(R.string.more_results, MAX_RESULTS),
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ChoiceButton(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val padding = PaddingValues(horizontal = 6.dp)
    if (selected) {
        Button(onClick, modifier, contentPadding = padding) { Text(text, maxLines = 1) }
    } else {
        OutlinedButton(onClick, modifier, contentPadding = padding) { Text(text, maxLines = 1) }
    }
}

// options: what is saved, and what is shown.
@Composable
fun ChoiceMenu(
    options: List<Pair<String, String>>,
    selected: String,
    modifier: Modifier,
    onPick: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val label = options.firstOrNull { it.first == selected }?.second.orEmpty()
    Box(modifier = modifier) {
        ChoiceButton("$label ▾", false, Modifier.fillMaxWidth()) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (value, name) ->
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = {
                        open = false
                        onPick(value)
                    }
                )
            }
        }
    }
}

private fun canNotify(context: Context): Boolean = Build.VERSION.SDK_INT < 33 ||
    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
    PackageManager.PERMISSION_GRANTED

fun hasLocation(context: Context): Boolean =
    context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

fun bestProvider(manager: LocationManager): String? = listOf(
    LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER
).firstOrNull { manager.allProviders.contains(it) && manager.isProviderEnabled(it) }

// Asks the phone for one position. The position is used once and never saved.
private fun locate(context: Context, onFound: (Location?) -> Unit) {
    val manager = context.getSystemService(LocationManager::class.java)
    val provider = bestProvider(manager)
    if (provider == null) {
        onFound(null)
        return
    }
    try {
        manager.getCurrentLocation(provider, null, context.mainExecutor) { onFound(it) }
    } catch (e: SecurityException) {
        onFound(null)
    }
}

private fun metersBetween(from: Location, to: Stop): Int {
    val result = FloatArray(1)
    Location.distanceBetween(from.latitude, from.longitude, to.lat, to.lon, result)
    return result[0].roundToInt()
}

private fun openLink(context: Context, address: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))) }
}
