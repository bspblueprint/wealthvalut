package com.wealthvault.app.ui.money

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.CarRepair
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.LocalCarWash
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.RequestQuote
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.HomeWork
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalGroceryStore
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Paid
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Work
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.wealthvault.app.domain.model.Cat
import com.wealthvault.app.domain.model.TxnCategory

fun TxnCategory.icon(): ImageVector = when (this) {
    TxnCategory.SALARY -> Icons.Filled.Work
    TxnCategory.FREELANCE -> Icons.Filled.Laptop
    TxnCategory.RENTAL -> Icons.Filled.HomeWork
    TxnCategory.DIVIDEND -> Icons.Filled.Paid
    TxnCategory.INTEREST -> Icons.Filled.Savings
    TxnCategory.BUSINESS -> Icons.Filled.Storefront
    TxnCategory.BONUS -> Icons.Filled.EmojiEvents
    TxnCategory.INVESTMENT_PROCEEDS -> Icons.Filled.TrendingUp
    TxnCategory.TAX_REFUND -> Icons.Filled.RequestQuote
    TxnCategory.OTHER_INCOME -> Icons.Filled.AttachMoney
    TxnCategory.REFUND -> Icons.Filled.Replay
    TxnCategory.HOME -> Icons.Filled.Home
    TxnCategory.FOOD -> Icons.Filled.Restaurant
    TxnCategory.GROCERIES -> Icons.Filled.LocalGroceryStore
    TxnCategory.TRANSPORT -> Icons.Filled.DirectionsBus
    TxnCategory.HEALTH -> Icons.Filled.LocalHospital
    TxnCategory.EDUCATION -> Icons.Filled.School
    TxnCategory.INSURANCE -> Icons.Filled.Shield
    TxnCategory.EMI -> Icons.Filled.AccountBalance
    TxnCategory.LOAN_INTEREST -> Icons.Filled.Percent
    TxnCategory.ENTERTAINMENT -> Icons.Filled.Movie
    TxnCategory.BILLS -> Icons.Filled.Receipt
    TxnCategory.SHOPPING -> Icons.Filled.ShoppingBag
    TxnCategory.TRAVEL -> Icons.Filled.Flight
    TxnCategory.SUBSCRIPTIONS -> Icons.Filled.Subscriptions
    TxnCategory.PERSONAL -> Icons.Filled.Spa
    TxnCategory.TAXES -> Icons.Filled.Gavel
    TxnCategory.CAR_CLEANING -> Icons.Filled.LocalCarWash
    TxnCategory.MILK -> Icons.Filled.LocalDrink
    TxnCategory.FUEL -> Icons.Filled.LocalGasStation
    TxnCategory.HOME_MAINTENANCE -> Icons.Filled.Handyman
    TxnCategory.TRANSFER_WIFE -> Icons.Filled.Favorite
    TxnCategory.ECOMMERCE -> Icons.Filled.LocalShipping
    TxnCategory.WALLET -> Icons.Filled.AccountBalanceWallet
    TxnCategory.CASH -> Icons.Filled.Payments
    TxnCategory.FAMILY -> Icons.Filled.CardGiftcard
    TxnCategory.OTHER -> Icons.Filled.MoreHoriz
    TxnCategory.INVESTMENT -> Icons.Filled.ShowChart
    TxnCategory.DIGI_GOLD -> Icons.Filled.Diamond
    TxnCategory.CARD_PAYMENT -> Icons.Filled.CreditCard
    TxnCategory.SELF_TRANSFER -> Icons.Filled.SwapHoriz
    TxnCategory.CAR_MAINTENANCE -> Icons.Filled.CarRepair
    TxnCategory.BIKE_MAINTENANCE -> Icons.Filled.TwoWheeler
    TxnCategory.CAN_WATER -> Icons.Filled.WaterDrop
    TxnCategory.FAMILY_SUPPORT -> Icons.Filled.FamilyRestroom
    TxnCategory.ELECTRICITY -> Icons.Filled.Bolt
    TxnCategory.BROADBAND -> Icons.Filled.Router
    TxnCategory.MOBILE_RECHARGE -> Icons.Filled.PhoneAndroid
    TxnCategory.GAS_BILL -> Icons.Filled.LocalFireDepartment
    TxnCategory.FRIEND_BORROW -> Icons.Filled.Handshake
    TxnCategory.FRIEND_REPAY -> Icons.Filled.Handshake
}

private val PALETTE = listOf(
    Color(0xFF2F6FDE), Color(0xFFE8833A), Color(0xFF12A27A), Color(0xFFD64545), Color(0xFF8E5CD9),
    Color(0xFF1FA2C4), Color(0xFFC59A2C), Color(0xFFDB5C9A), Color(0xFF5E8C31), Color(0xFF6D7A8C),
    Color(0xFF0E3B5C), Color(0xFFB0602A),
)

fun TxnCategory.color(): Color = when (this) {
    TxnCategory.SALARY, TxnCategory.FREELANCE, TxnCategory.RENTAL, TxnCategory.INTEREST, TxnCategory.DIVIDEND,
    TxnCategory.BUSINESS, TxnCategory.BONUS, TxnCategory.TAX_REFUND, TxnCategory.OTHER_INCOME -> Color(0xFF12A27A)
    TxnCategory.REFUND -> Color(0xFF1FA2C4)
    TxnCategory.INVESTMENT, TxnCategory.INVESTMENT_PROCEEDS -> Color(0xFF0E3B5C)
    TxnCategory.DIGI_GOLD -> Color(0xFFC59A2C)
    TxnCategory.CARD_PAYMENT, TxnCategory.SELF_TRANSFER, TxnCategory.OTHER -> Color(0xFF6D7A8C)
    TxnCategory.FRIEND_BORROW, TxnCategory.FRIEND_REPAY -> Color(0xFF8E5CD9)
    else -> PALETTE[ordinal % PALETTE.size]
}

/** Icon and colour for any category; your own get a tag icon and a colour picked from their name. */
fun Cat.icon(): ImageVector = if (isCustom) Icons.AutoMirrored.Filled.Label else base.icon()

fun Cat.color(): Color = if (!isCustom) base.color() else PALETTE[(custom.orEmpty().lowercase().hashCode() and 0x7fffffff) % PALETTE.size]
