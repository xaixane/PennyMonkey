package app.pennymonkey

import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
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

/** Material Symbols line icons, by key. */
val ICONS: Map<String, Int> = mapOf(
    "activity" to R.drawable.s_activity,
    "add" to R.drawable.s_add,
    "baby" to R.drawable.s_baby,
    "back" to R.drawable.s_back,
    "bank" to R.drawable.s_bank,
    "bills" to R.drawable.s_bills,
    "book" to R.drawable.s_book,
    "calendar" to R.drawable.s_calendar,
    "card" to R.drawable.s_card,
    "chart" to R.drawable.s_chart,
    "clothes" to R.drawable.s_clothes,
    "coffee" to R.drawable.s_coffee,
    "coin" to R.drawable.s_coin,
    "disk" to R.drawable.s_disk,
    "down" to R.drawable.s_down,
    "education" to R.drawable.s_education,
    "folders" to R.drawable.s_folders,
    "food" to R.drawable.s_food,
    "freelance" to R.drawable.s_freelance,
    "fuel" to R.drawable.s_fuel,
    "fun" to R.drawable.s_fun,
    "game" to R.drawable.s_game,
    "gear" to R.drawable.s_gear,
    "gift" to R.drawable.s_gift,
    "groceries" to R.drawable.s_groceries,
    "health" to R.drawable.s_health,
    "interest" to R.drawable.s_interest,
    "keypad" to R.drawable.s_keypad,
    "look" to R.drawable.s_look,
    "love" to R.drawable.s_love,
    "memo" to R.drawable.s_memo,
    "menu" to R.drawable.s_menu,
    "music" to R.drawable.s_music,
    "next" to R.drawable.s_next,
    "other" to R.drawable.s_other,
    "pet" to R.drawable.s_pet,
    "phone" to R.drawable.s_phone,
    "pizza" to R.drawable.s_pizza,
    "power" to R.drawable.s_power,
    "quick" to R.drawable.s_quick,
    "refund" to R.drawable.s_refund,
    "rent" to R.drawable.s_rent,
    "repair" to R.drawable.s_repair,
    "repeat" to R.drawable.s_repeat,
    "salary" to R.drawable.s_salary,
    "shopping" to R.drawable.s_shopping,
    "sport" to R.drawable.s_sport,
    "transport" to R.drawable.s_transport,
    "trash" to R.drawable.s_trash,
    "travel" to R.drawable.s_travel,
    "up" to R.drawable.s_up,
    "water" to R.drawable.s_water,
)

/** The icons offered for a category. */
val CATEGORY_ICONS = listOf(
    "food", "groceries", "coffee", "pizza", "transport", "fuel", "rent", "bills", "power", "water", "phone",
    "shopping", "clothes", "health", "sport", "fun", "game", "music", "travel", "education", "book", "pet", "baby",
    "repair", "love", "salary", "freelance", "refund", "gift", "interest", "bank", "coin", "other",
)

@Composable
fun Glyph(key: String, size: Dp = 24.dp, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) =
    Icon(painterResource(ICONS[key] ?: R.drawable.s_other), contentDescription = null, modifier = modifier.size(size), tint = tint)

/** A softly raised round face with an arrow in a ring: up for money out, down for money in. */
@Composable
fun ArrowDisc(isIn: Boolean, size: Dp = 56.dp) {
    val top = lerp(Raised, Ink, 0.14f)
    Box(
        Modifier.size(size)
            .shadow(6.dp, CircleShape)
            .background(Brush.verticalGradient(listOf(top, Raised)), CircleShape)
            .border(1.dp, Brush.verticalGradient(listOf(Ink.copy(alpha = 0.35f), Line)), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(size * 0.7f).border(1.5.dp, Ink, CircleShape), contentAlignment = Alignment.Center) {
            Glyph(if (isIn) "down" else "up", size * 0.4f, tint = Ink)
        }
    }
}
