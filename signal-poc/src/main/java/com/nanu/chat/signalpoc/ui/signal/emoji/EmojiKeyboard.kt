package com.nanu.chat.signalpoc.ui.signal.emoji

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.icu.lang.UCharacter
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nanu.chat.signalpoc.ui.signal.emoji.EmojiRecents
import com.nanu.chat.signalpoc.ui.signal.emoji.EmojiTonePrefs
import com.nanu.chat.signalpoc.ui.signal.emoji.LiveEmojiEffects
import com.nanu.chat.signalpoc.ui.signal.emoji.LiveEmojiEffect
import com.nanu.chat.signalpoc.ui.signal.emoji.normalizeEmoji
import com.nanu.chat.signalpoc.ui.theme.Mint
import com.nanu.chat.signalpoc.ui.theme.MistMuted
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * One emoji tile, located inside a sprite sheet.
 *
 * The data file lists every visual variant for a tile (base form first, then
 * skin tones). Tapping inserts [text]; long-pressing opens the variant picker.
 */
data class EmojiCell(
  val sprite: String,
  val row: Int,
  val column: Int,
  /** Base form first, then alternates such as skin tones. Never empty. */
  val variants: List<String>
) {
  /** The string inserted by a plain tap. */
  val text: String get() = variants.first()

  val hasVariants: Boolean get() = variants.size > 1

  /** Unicode name of the base code point, used by the search field. */
  val searchName: String by lazy {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return@lazy ""
    runCatching { UCharacter.getName(text.codePointAt(0)) }.getOrNull().orEmpty().uppercase()
  }
}

data class EmojiCategoryDef(
  val key: String,
  val title: String,
  val sprites: List<String>
)

/**
 * Category order matches EmojiCategory.kt exactly: People, Nature, Foods,
 * Activity, Places, Objects, Symbols, Flags.
 */
val SignalEmojiCategories: List<EmojiCategoryDef> = listOf(
  EmojiCategoryDef("People", "Smileys & People", (0..10).map { "People_$it" }),
  EmojiCategoryDef("Nature", "Animals & Nature", listOf("Nature")),
  EmojiCategoryDef("Foods", "Food & Drink", listOf("Foods")),
  EmojiCategoryDef("Activity", "Activity", listOf("Activity")),
  EmojiCategoryDef("Places", "Travel & Places", listOf("Places")),
  EmojiCategoryDef("Objects", "Objects", listOf("Objects_0", "Objects_1")),
  EmojiCategoryDef("Symbols", "Symbols", listOf("Symbols")),
  EmojiCategoryDef("Flags", "Flags", listOf("Flags_0", "Flags_1"))
)

object EmojiMetrics {
  const val TILE_PX = 66
  const val PER_ROW = 16
}

/** Stable key for the pseudo-category that lists recently used emoji. */
const val RecentsKey = "Recents"

/**
 * Decodes one entry of `emoji_data.json`.
 *
 * Each entry is a run of UTF-16 code units written as 4 hex digits per unit
 * without separators ("d83dde00"); a surrogate pair therefore arrives as two
 * consecutive 4-digit units and reassembles into one code point.
 */
private fun decodeCodeUnits(raw: String): String {
  val cleaned = raw.filter { it != '-' }
  if (cleaned.isEmpty()) return ""
  val out = StringBuilder(cleaned.length / 4)
  var index = 0
  while (index + 4 <= cleaned.length) {
    val unit = cleaned.substring(index, index + 4).toIntOrNull(16)
    if (unit != null) out.append(unit.toChar())
    index += 4
  }
  return out.toString()
}

/**
 * Parses `assets/emoji/emoji_data.json` into a flat, category-ordered list.
 *
 * The JSON maps a sprite name to a flat array of tiles; each tile is an array
 * of variants. Position in the array *is* the sprite position, so tile `i` is
 * at column `i % 16`, row `i / 16`.
 */
class EmojiCatalog private constructor(
  private val byCategory: Map<String, List<EmojiCell>>
) {
  fun cellsFor(categoryKey: String): List<EmojiCell> =
    byCategory[categoryKey].orEmpty()

  val all: List<EmojiCell> = byCategory.values.flatten()

  /** Case-insensitive search over Unicode names, e.g. "cat" -> CAT FACE. */
  fun search(query: String): List<EmojiCell> {
    val needle = query.trim().uppercase()
    if (needle.isEmpty()) return emptyList()
    return all.filter { it.searchName.contains(needle) }
  }

  companion object {
    private var cached: EmojiCatalog? = null

    fun load(context: Context): EmojiCatalog {
      cached?.let { return it }

      val json = context.assets.open("emoji/emoji_data.json").bufferedReader().use { it.readText() }
      val root = JSONObject(json)
      val emoji = root.getJSONObject("emoji")
      val categories = linkedMapOf<String, MutableList<EmojiCell>>()

      SignalEmojiCategories.forEach { category ->
        val cells = mutableListOf<EmojiCell>()
        category.sprites.forEach { spriteName ->
          val sprite = emoji.optJSONArray(spriteName) ?: return@forEach
          for (index in 0 until sprite.length()) {
            val parts = sprite.getJSONArray(index)
            val variants = buildList {
              for (part in 0 until parts.length()) {
                val text = decodeCodeUnits(parts.getString(part))
                if (text.isNotEmpty() && text !in this) add(text)
              }
            }
            if (variants.isEmpty()) continue

            cells += EmojiCell(
              sprite = spriteName,
              row = index / EmojiMetrics.PER_ROW,
              column = index % EmojiMetrics.PER_ROW,
              variants = variants
            )
          }
        }
        categories[category.key] = cells
      }

      return EmojiCatalog(categories).also { cached = it }
    }
  }
}

/** Recently used emoji, most-recent-first, persisted across launches. */
object EmojiRecents {
  private const val PREFS = "nanuchat_emoji"
  private const val KEY = "recents"
  private const val MAX = 48

  fun load(context: Context): List<String> {
    val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      .getString(KEY, null) ?: return emptyList()
    return runCatching {
      val array = JSONArray(raw)
      (0 until array.length()).map { array.getString(it) }
    }.getOrDefault(emptyList())
  }

  /** Records [emoji] as most recent and returns the updated list. */
  fun record(context: Context, emoji: String): List<String> {
    val updated = (listOf(emoji) + load(context).filter { it != emoji }).take(MAX)
    runCatching {
      val array = JSONArray()
      updated.forEach { array.put(it) }
      context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY, array.toString())
        .apply()
    }
    return updated
  }
}

/** Remembers the last skin tone chosen for each emoji, like WhatsApp. */
object EmojiTonePrefs {
  private const val PREFS = "nanuchat_emoji"
  private const val KEY = "tones"

  fun load(context: Context): Map<String, String> {
    val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      .getString(KEY, null) ?: return emptyMap()
    return runCatching {
      val json = JSONObject(raw)
      buildMap {
        json.keys().forEach { base -> put(base, json.getString(base)) }
      }
    }.getOrDefault(emptyMap())
  }

  fun record(context: Context, base: String, variant: String): Map<String, String> {
    val updated = load(context).toMutableMap()
    if (variant == base) updated.remove(base) else updated[base] = variant
    runCatching {
      val json = JSONObject()
      updated.forEach { (key, value) -> json.put(key, value) }
      context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY, json.toString())
        .apply()
    }
    return updated
  }
}

/** Decoded sprite sheet plus a per-sheet cell cache. */
class EmojiSpriteSheets(private val context: Context) {

  private val sheets = mutableMapOf<String, Bitmap?>()
  private val cache = mutableMapOf<String, ImageBitmap>()

  fun bitmapFor(cell: EmojiCell): ImageBitmap? {
    val key = "${cell.sprite}/${cell.row}/${cell.column}"
    cache[key]?.let { return it }

    val sheet = sheets.getOrPut(cell.sprite) {
      runCatching {
        context.assets.open("emoji/${cell.sprite}.webp").use { BitmapFactory.decodeStream(it) }
      }.getOrNull()
    } ?: return null

    val x = cell.column * EmojiMetrics.TILE_PX
    val y = cell.row * EmojiMetrics.TILE_PX

    if (x + EmojiMetrics.TILE_PX > sheet.width || y + EmojiMetrics.TILE_PX > sheet.height) {
      return null
    }

    val tile = Bitmap.createBitmap(sheet, x, y, EmojiMetrics.TILE_PX, EmojiMetrics.TILE_PX)
    return tile.asImageBitmap().also { cache[key] = it }
  }
}

/** A single emoji, drawn from the sprite sheet at 36dp inside a 48dp cell. */
@Composable
fun EmojiImage(
  cell: EmojiCell,
  sheets: EmojiSpriteSheets,
  modifier: Modifier = Modifier,
  size: Int = 36
) {
  val image = remember(cell, sheets) { sheets.bitmapFor(cell) }

  Box(modifier = modifier.size(size.dp), contentAlignment = Alignment.Center) {
    if (image != null) {
      Image(
        bitmap = image,
        contentDescription = cell.text,
        modifier = Modifier.size(size.dp)
      )
    } else {
      // Fallback so a missing asset degrades instead of crashing.
      Text(text = cell.text, style = MaterialTheme.typography.bodyLarge)
    }
  }
}

/** Which panel the segmented control is showing. */
enum class EmojiTab { Emoji, Gif, Sticker }

/** One swipeable page of the emoji pager. */
private data class EmojiPage(val key: String, val title: String)

/**
 * Signal's emoji keyboard: search, Emoji/GIF/Sticker segmented control,
 * backspace, category title, 8-column grid and an icon category rail.
 *
 * Categories live in a horizontal pager so a sideways swipe moves to the
 * neighbouring page, and every page keeps its own scroll position so scrolling
 * one category never moves the others.
 *
 * Long-pressing a tile opens a magnifier: drag left/right to pick a skin-tone
 * variant, release to insert it.
 *
 * Put this inside a KeyboardSheetScaffold slot (see KeyboardSheetController.kt)
 * so it shares the IME height and hand-off behavior.
 *
 * @param recents most-recent-first emoji strings, persisted by the caller.
 * @param onPick invoked with the emoji string to insert.
 * @param onBackspace deletes the character before the caret in the composer.
 */
@Composable
fun EmojiKeyboard(
  recents: List<String>,
  onPick: (String) -> Unit,
  onBackspace: () -> Unit,
  onSearchFocusChange: (Boolean) -> Unit = {},
  stickers: List<com.nanu.chat.signalpoc.data.Sticker> = emptyList(),
  stickersImporting: Boolean = false,
  onImportStickers: () -> Unit = {},
  onPickStickerFiles: () -> Unit = {},
  onPickSticker: (com.nanu.chat.signalpoc.data.Sticker) -> Unit = {},
  onRemoveSticker: (com.nanu.chat.signalpoc.data.Sticker) -> Unit = {},
  stickerRecents: List<String> = emptyList(),
  stickerFavorites: List<String> = emptyList(),
  onPickGif: (GifItem) -> Unit = {},
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  val catalog = remember(context) { EmojiCatalog.load(context) }
  val sheets = remember(context) { EmojiSpriteSheets(context) }
  val scope = rememberCoroutineScope()

  val recentCells = remember(recents, catalog) {
    // Recents can hold a skin-toned form; resolve it back to its base tile so
    // the entry survives, and draw the toned glyph on top.
    // Also normalize (strip variation selector) so recents with FE0F match catalog.
    val index = catalog.all
      .flatMap { cell -> cell.variants.map { variant -> normalizeEmoji(variant) to cell } }
      .toMap()
    val seen = mutableSetOf<String>()
    recents.mapNotNull { raw ->
      val cell = index[normalizeEmoji(raw)] ?: return@mapNotNull null
      val key = "${cell.sprite}/${cell.row}/${cell.column}"
      if (seen.add(key)) cell else null
    }
  }

  var tab by remember { mutableStateOf(EmojiTab.Emoji) }
  var searchActive by remember { mutableStateOf(false) }
  var query by remember { mutableStateOf("") }
  // WhatsApp's sticker rail has a "My stickers" entry, then "Recents", then packs.
  var stickerRecentsOnly by remember { mutableStateOf(false) }
  var stickerFavoritesOnly by remember { mutableStateOf(false) }
  var selectedStickerPack by remember { mutableStateOf<String?>(null) }
  val searching = searchActive && query.isNotBlank()

  val recentStickers = remember(stickers, stickerRecents) {
    val byId = stickers.associateBy { it.id }
    stickerRecents.mapNotNull { byId[it] }
  }

  // "My stickers" is resolved against the library, newest favourite first.
  val favoriteStickers = remember(stickers, stickerFavorites) {
    val byId = stickers.associateBy { it.id }
    stickerFavorites.mapNotNull { byId[it] }
  }

  // WhatsApp reuses one search field for the active tab, so the hint follows
  // the tab: emoji, GIPHY, or the local sticker library.
  val searchHint = when (tab) {
    EmojiTab.Emoji -> "Search"
    EmojiTab.Gif -> "Search GIPHY"
    EmojiTab.Sticker -> "Search stickers"
  }

  val pages = remember(recentCells.isNotEmpty()) {
    buildList {
      if (recentCells.isNotEmpty()) add(EmojiPage(RecentsKey, "Recents"))
      SignalEmojiCategories.forEach { add(EmojiPage(it.key, it.title)) }
    }
  }
  val pagerState = rememberPagerState(pageCount = { pages.size })
  val currentPage = pages.getOrNull(pagerState.currentPage) ?: pages.first()

  // Every category owns its grid state, so switching pages never inherits the
  // previous page's offset.
  val gridStates = remember { mutableMapOf<String, LazyGridState>() }

  // Long-press magnifier: which tile, and which of its variants is selected.
  var toneCell by remember { mutableStateOf<EmojiCell?>(null) }
  var toneIndex by remember { mutableIntStateOf(0) }
  // Last tone per emoji, so a plain tap keeps using the tone already chosen.
  var toneChoices by remember { mutableStateOf(EmojiTonePrefs.load(context)) }

  val pickEmoji: (EmojiCell, String) -> Unit = { cell, variant ->
    onPick(variant)
    toneChoices = EmojiTonePrefs.record(context, cell.text, variant)
  }

  val tapEmoji: (EmojiCell) -> Unit = { cell ->
    val chosen = toneChoices[cell.text]?.takeIf { it in cell.variants } ?: cell.text
    onPick(chosen)
  }

  val startTone: (EmojiCell) -> Unit = { cell ->
    toneCell = cell
    toneIndex = cell.variants.indexOf(toneChoices[cell.text]).coerceAtLeast(0)
  }

  val moveTone: (Int) -> Unit = { delta ->
    val cell = toneCell
    if (cell != null) {
      toneIndex = (toneIndex + delta).coerceIn(0, cell.variants.lastIndex)
    }
  }

  val endTone: (Boolean) -> Unit = { commit ->
    val cell = toneCell
    if (commit && cell != null) {
      pickEmoji(cell, cell.variants.getOrElse(toneIndex) { cell.text })
    }
    toneCell = null
    toneIndex = 0
  }

  val searchCells = remember(searching, query, catalog) {
    if (searching) catalog.search(query) else emptyList()
  }

  Column(modifier = modifier.fillMaxWidth()) {
    EmojiToolbar(
      searchActive = searchActive,
      hint = searchHint,
      query = query,
      onQueryChange = { query = it },
      onStartSearch = { searchActive = true },
      onClearSearch = {
        searchActive = false
        query = ""
        onSearchFocusChange(false)
      },
      tab = tab,
      onTabSelected = { next ->
        // Switching tabs always drops search mode so the system keyboard does
        // not stay up over the GIF/sticker panels; WhatsApp clears the field
        // when the tab changes.
        if (next != tab) {
          searchActive = false
          query = ""
          onSearchFocusChange(false)
        }
        tab = next
      },
      onSearchFocusChange = { focused ->
        if (focused) searchActive = true
        onSearchFocusChange(focused)
      }
    )

    Box(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f)
    ) {
      when {
        tab == EmojiTab.Gif -> GifPanel(query = query, onSend = onPickGif)
        tab == EmojiTab.Sticker -> StickerPanel(
          stickers = stickers,
          importing = stickersImporting,
          onImportFromWhatsApp = onImportStickers,
          onPickFiles = onPickStickerFiles,
          onPick = onPickSticker,
          query = query,
          recents = recentStickers,
          recentsOnly = stickerRecentsOnly,
          selectedPackId = selectedStickerPack,
          favorites = favoriteStickers,
          favoritesOnly = stickerFavoritesOnly,
          onRemove = onRemoveSticker
        )
        searching -> {
          if (searchCells.isEmpty()) {
            EmptyPanel("No emoji found")
          } else {
            EmojiGrid(
              cells = searchCells,
              state = remember(gridStates) {
                gridStates.getOrPut("__search__") { LazyGridState() }
              },
              sheets = sheets,
              onPick = tapEmoji,
              onToneStart = startTone,
              onToneMove = moveTone,
              onToneEnd = endTone,
              variantText = { cell -> toneChoices[cell.text] }
            )
          }
        }
        else -> HorizontalPager(
          state = pagerState,
          modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(),
          key = { pages[it].key }
        ) { pageIndex ->
          val page = pages[pageIndex]
          EmojiGrid(
            cells = if (page.key == RecentsKey) recentCells else catalog.cellsFor(page.key),
            state = remember(page.key) {
              gridStates.getOrPut(page.key) { LazyGridState() }
            },
            sheets = sheets,
            onPick = tapEmoji,
            onToneStart = startTone,
            onToneMove = moveTone,
            onToneEnd = endTone,
            variantText = { cell -> toneChoices[cell.text] }
          )
        }
      }

      // Magnifier. It is drawn above the grid and never takes touches: the
      // finger keeps driving the tile underneath.
      toneCell?.let { cell ->
        VariantMagnifier(
          cell = cell,
          sheets = sheets,
          selected = toneIndex,
          modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 6.dp)
        )
      }
    }

    // WhatsApp swaps the bottom strip per tab: emoji category rail for emoji,
    // sticker packs for stickers, and nothing at all for GIFs.
    when (tab) {
      EmojiTab.Emoji -> CategoryRail(
        selected = if (!searching) currentPage.key else null,
        pages = pages,
        onSelect = { key ->
          tab = EmojiTab.Emoji
          searchActive = false
          query = ""
          val target = pages.indexOfFirst { it.key == key }
          if (target >= 0) scope.launch { pagerState.animateScrollToPage(target) }
        },
        onBackspace = onBackspace
      )
      EmojiTab.Sticker -> StickerPackRail(
        stickers = stickers,
        importing = stickersImporting,
        onImport = onImportStickers,
        onBackspace = onBackspace,
        recents = recentStickers,
        recentsSelected = stickerRecentsOnly,
        selectedPackId = selectedStickerPack,
        onSelectRecents = {
          stickerFavoritesOnly = false
          stickerRecentsOnly = true
        },
        onSelectPack = { id ->
          stickerFavoritesOnly = false
          stickerRecentsOnly = false
          // A blank id is the "All stickers" entry, i.e. no pack filter.
          selectedStickerPack = id.ifBlank { null }
        },
        favorites = favoriteStickers,
        favoritesSelected = stickerFavoritesOnly,
        onSelectFavorites = {
          stickerRecentsOnly = false
          stickerFavoritesOnly = true
        }
      )
      EmojiTab.Gif -> Unit
    }
  }
}

@Composable
private fun EmojiGrid(
  cells: List<EmojiCell>,
  state: LazyGridState,
  sheets: EmojiSpriteSheets,
  onPick: (EmojiCell) -> Unit,
  onToneStart: (EmojiCell) -> Unit,
  onToneMove: (Int) -> Unit,
  onToneEnd: (Boolean) -> Unit,
  variantText: (EmojiCell) -> String? = { null }
) {
  if (cells.isEmpty()) {
    EmptyPanel("No recent emoji yet")
    return
  }
  LazyVerticalGrid(
    columns = GridCells.Fixed(8),
    state = state,
    // Fill the page: a short grid (Recents with a few tiles) would otherwise
    // wrap its content height and the pager would centre it, leaving a blank
    // band above the first row.
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
  ) {
    items(
      cells,
      key = { cell -> "${cell.sprite}/${cell.row}/${cell.column}" }
    ) { cell ->
      EmojiTapTarget(
        cell = cell,
        sheets = sheets,
        onPick = onPick,
        onToneStart = onToneStart,
        onToneMove = onToneMove,
        onToneEnd = onToneEnd,
        variantText = variantText(cell)
      )
    }
  }
}

@Composable
private fun EmojiToolbar(
  searchActive: Boolean,
  hint: String,
  query: String,
  onQueryChange: (String) -> Unit,
  onStartSearch: () -> Unit,
  onClearSearch: () -> Unit,
  tab: EmojiTab,
  onTabSelected: (EmojiTab) -> Unit,
  onSearchFocusChange: (Boolean) -> Unit
) {
  val focusRequester = remember { FocusRequester() }

  // WhatsApp focuses the field as soon as search mode opens.
  LaunchedEffect(searchActive) {
    if (searchActive) runCatching { focusRequester.requestFocus() }
  }

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(52.dp)
      .padding(start = 8.dp, end = 4.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    // Search pill. Tapping it (when idle) opens search mode; the tabs stay
    // visible to the right, exactly like WhatsApp's emoji tray header.
    Box(
      modifier = Modifier
        .weight(1f)
        .height(38.dp)
        .clip(RoundedCornerShape(50))
        .background(MaterialTheme.colorScheme.surfaceVariant)
        .then(if (searchActive) Modifier else Modifier.clickable { onStartSearch() })
        .padding(start = 14.dp, end = 6.dp),
      contentAlignment = Alignment.CenterStart
    ) {
      if (searchActive) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = null,
            tint = MistMuted,
            modifier = Modifier.size(17.dp)
          )
          Spacer(Modifier.width(10.dp))
          BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
              color = MaterialTheme.colorScheme.onSurface
            ),
            cursorBrush = SolidColor(Mint),
            modifier = Modifier
              .weight(1f)
              .focusRequester(focusRequester)
              .onFocusChanged { onSearchFocusChange(it.isFocused) },
            decorationBox = { inner ->
              Box(contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                  Text(
                    text = hint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MistMuted
                  )
                }
                inner()
              }
            }
          )
          if (query.isNotEmpty()) {
            Box(
              modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .clickable { onQueryChange("") },
              contentAlignment = Alignment.Center
            ) {
              Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Clear search",
                tint = MistMuted,
                modifier = Modifier.size(16.dp)
              )
            }
          }
        }
      } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Filled.Search,
            contentDescription = "Search emoji",
            tint = MistMuted,
            modifier = Modifier.size(18.dp)
          )
          Spacer(Modifier.width(10.dp))
          Text(
            text = hint,
            style = MaterialTheme.typography.bodyMedium,
            color = MistMuted
          )
        }
      }
    }

    if (searchActive) {
      // The back arrow leaves search mode, matching WhatsApp's header.
      IconButton(onClick = onClearSearch, modifier = Modifier.size(38.dp)) {
        Icon(
          imageVector = Icons.Filled.Close,
          contentDescription = "Close search",
          tint = MistMuted,
          modifier = Modifier.size(20.dp)
        )
      }
    }

    EmojiTabButton(selected = tab == EmojiTab.Emoji, onClick = { onTabSelected(EmojiTab.Emoji) }) {
      Icon(
        imageVector = Icons.Filled.EmojiEmotions,
        contentDescription = "Emoji",
        tint = if (tab == EmojiTab.Emoji) Mint else MistMuted,
        modifier = Modifier.size(22.dp)
      )
    }
    EmojiTabButton(selected = tab == EmojiTab.Gif, onClick = { onTabSelected(EmojiTab.Gif) }) {
      Text(
        text = "GIF",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = if (tab == EmojiTab.Gif) Mint else MistMuted
      )
    }
    EmojiTabButton(selected = tab == EmojiTab.Sticker, onClick = { onTabSelected(EmojiTab.Sticker) }) {
      Icon(
        imageVector = Icons.Filled.StickyNote2,
        contentDescription = "Stickers",
        tint = if (tab == EmojiTab.Sticker) Mint else MistMuted,
        modifier = Modifier.size(22.dp)
      )
    }
  }
}

@Composable
private fun EmojiTabButton(
  selected: Boolean,
  onClick: () -> Unit,
  content: @Composable () -> Unit
) {
  Box(
    modifier = Modifier
      .size(42.dp)
      .clip(CircleShape)
      .background(if (selected) Mint.copy(alpha = 0.14f) else Color.Transparent)
      .clickable { onClick() },
    contentAlignment = Alignment.Center
  ) {
    content()
  }
}

@Composable
internal fun EmptyPanel(message: String) {
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .fillMaxHeight(),
    contentAlignment = Alignment.Center
  ) {
    Text(
      text = message,
      style = MaterialTheme.typography.bodyMedium,
      color = MistMuted,
      textAlign = TextAlign.Center
    )
  }
}

/**
 * Enlarged preview of the tile under the finger plus its variants. The
 * selected variant is highlighted; the caller decides when to insert it.
 */
@Composable
private fun VariantMagnifier(
  cell: EmojiCell,
  sheets: EmojiSpriteSheets,
  selected: Int,
  modifier: Modifier = Modifier
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surfaceVariant,
    tonalElevation = 6.dp,
    shadowElevation = 8.dp
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      // Big preview of the currently selected variant.
      val current = cell.variants.getOrElse(selected) { cell.text }
      Text(text = current, fontSize = 34.sp)

      if (cell.hasVariants) {
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          cell.variants.forEachIndexed { index, emoji ->
            Box(
              modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(
                  if (index == selected) Mint.copy(alpha = 0.28f) else Color.Transparent
                ),
              contentAlignment = Alignment.Center
            ) {
              Text(text = emoji, fontSize = 18.sp)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun EmojiTapTarget(
  cell: EmojiCell,
  sheets: EmojiSpriteSheets,
  onPick: (EmojiCell) -> Unit,
  onToneStart: (EmojiCell) -> Unit,
  onToneMove: (Int) -> Unit,
  onToneEnd: (Boolean) -> Unit,
  variantText: String? = null
) {
  val density = LocalDensity.current
  // One variant step per 32dp of horizontal travel, so a short slide reaches
  // every skin tone without leaving the tile.
  val stepPx = with(density) { 32.dp.toPx() }
  var dragged by remember(cell) { mutableStateOf(0f) }

  Box(
    modifier = Modifier
      .size(44.dp)
      .clip(RoundedCornerShape(10.dp))
      .clickable { onPick(cell) }
      .pointerInput(cell) {
        detectDragGesturesAfterLongPress(
          onDragStart = {
            dragged = 0f
            onToneStart(cell)
          },
          onDrag = { change, dragAmount ->
            change.consume()
            dragged += dragAmount.x
            val steps = (dragged / stepPx).roundToInt()
            if (steps != 0) {
              onToneMove(steps)
              dragged -= steps * stepPx
            }
          },
          onDragEnd = { onToneEnd(true) },
          onDragCancel = { onToneEnd(false) }
        )
      },
    contentAlignment = Alignment.Center
  ) {
    if (variantText != null && variantText != cell.text) {
      Text(text = variantText, fontSize = 30.sp)
    } else {
      EmojiImage(cell = cell, sheets = sheets, size = 34)
    }
  }
}

/** WhatsApp's bottom rail: a scrollable category strip plus a fixed backspace. */
@Composable
private fun CategoryRail(
  selected: String?,
  pages: List<EmojiPage>,
  onSelect: (String) -> Unit,
  onBackspace: () -> Unit
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(48.dp)
      .background(MaterialTheme.colorScheme.surface),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Row(
      modifier = Modifier
        .weight(1f)
        .fillMaxHeight()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 2.dp),
      horizontalArrangement = Arrangement.spacedBy(0.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      pages.forEach { page ->
        val active = page.key == selected
        Box(
          modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (active) Mint.copy(alpha = 0.14f) else Color.Transparent)
            .clickable { onSelect(page.key) },
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = categoryIcon(page.key),
            contentDescription = page.title,
            tint = if (active) Mint else MistMuted,
            modifier = Modifier.size(19.dp)
          )
        }
      }
    }

    // WhatsApp keeps the delete key visible at the right edge of the rail.
    IconButton(onClick = onBackspace, modifier = Modifier.size(48.dp)) {
      Icon(
        imageVector = Icons.AutoMirrored.Filled.Backspace,
        contentDescription = "Delete",
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(24.dp)
      )
    }
  }
}

private fun categoryIcon(key: String): ImageVector = when (key) {
  RecentsKey -> Icons.Filled.Schedule
  "People" -> Icons.Filled.EmojiEmotions
  "Nature" -> Icons.Filled.Pets
  "Foods" -> Icons.Filled.Restaurant
  "Activity" -> Icons.Filled.SportsSoccer
  "Places" -> Icons.Filled.DirectionsCar
  "Objects" -> Icons.Filled.Lightbulb
  "Symbols" -> Icons.Filled.Tag
  "Flags" -> Icons.Filled.Flag
  else -> Icons.Filled.EmojiEmotions
}
