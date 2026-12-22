package app.pennymonkey

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Third-party 3D icons, by key. */
val ICONS: Map<String, Int> = mapOf(
    "activity" to R.drawable.i_activity,
    "add" to R.drawable.i_add,
    "baby" to R.drawable.i_baby,
    "bank" to R.drawable.i_bank,
    "bills" to R.drawable.i_bills,
    "book" to R.drawable.i_book,
    "calendar" to R.drawable.i_calendar,
    "card" to R.drawable.i_card,
    "chart" to R.drawable.i_chart,
    "clothes" to R.drawable.i_clothes,
    "coffee" to R.drawable.i_coffee,
    "coin" to R.drawable.i_coin,
    "disk" to R.drawable.i_disk,
    "down" to R.drawable.i_down,
    "education" to R.drawable.i_education,
    "folders" to R.drawable.i_folders,
    "food" to R.drawable.i_food,
    "freelance" to R.drawable.i_freelance,
    "fuel" to R.drawable.i_fuel,
    "fun" to R.drawable.i_fun,
    "game" to R.drawable.i_game,
    "gear" to R.drawable.i_gear,
    "gift" to R.drawable.i_gift,
    "groceries" to R.drawable.i_groceries,
    "health" to R.drawable.i_health,
    "interest" to R.drawable.i_interest,
    "keypad" to R.drawable.i_keypad,
    "look" to R.drawable.i_look,
    "love" to R.drawable.i_love,
    "memo" to R.drawable.i_memo,
    "music" to R.drawable.i_music,
    "other" to R.drawable.i_other,
    "pet" to R.drawable.i_pet,
    "phone" to R.drawable.i_phone,
    "pizza" to R.drawable.i_pizza,
    "power" to R.drawable.i_power,
    "quick" to R.drawable.i_quick,
    "refund" to R.drawable.i_refund,
    "rent" to R.drawable.i_rent,
    "repair" to R.drawable.i_repair,
    "repeat" to R.drawable.i_repeat,
    "salary" to R.drawable.i_salary,
    "shopping" to R.drawable.i_shopping,
    "sport" to R.drawable.i_sport,
    "transport" to R.drawable.i_transport,
    "trash" to R.drawable.i_trash,
    "travel" to R.drawable.i_travel,
    "up" to R.drawable.i_up,
    "water" to R.drawable.i_water,
)

/** The icons offered for a category. */
val CATEGORY_ICONS = listOf(
    "food", "groceries", "coffee", "pizza", "transport", "fuel", "rent", "bills", "power", "water", "phone",
    "shopping", "clothes", "health", "sport", "fun", "game", "music", "travel", "education", "book", "pet", "baby",
    "repair", "love", "salary", "freelance", "refund", "gift", "interest", "bank", "coin", "other",
)

@Composable
fun Glyph(key: String, size: Dp = 28.dp, modifier: Modifier = Modifier) =
    Image(painterResource(ICONS[key] ?: R.drawable.i_other), contentDescription = null, modifier = modifier.size(size))

/** A raised, glossy round button face with a 3D arrow on it: up for money out, down for money in. */
@Composable
fun ArrowDisc(isIn: Boolean, size: Dp = 56.dp) {
    val tone = if (isIn) In else Out
    Box(
        Modifier.size(size)
            .shadow(6.dp, CircleShape)
            .background(Brush.verticalGradient(listOf(lerp(tone, Color.White, 0.75f), lerp(tone, Color.White, 0.25f), tone)), CircleShape)
            .border(1.5.dp, Brush.verticalGradient(listOf(Color.White, lerp(tone, Color.Black, 0.35f))), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(size * 0.76f)
                .background(Brush.verticalGradient(listOf(lerp(tone, Color.Black, 0.45f), lerp(tone, Color.Black, 0.15f))), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Glyph(if (isIn) "down" else "up", size * 0.56f) }
    }
}
