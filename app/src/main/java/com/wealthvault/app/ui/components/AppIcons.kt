package com.wealthvault.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BeachAccess
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Work
import androidx.compose.ui.graphics.vector.ImageVector
import com.wealthvault.app.domain.model.AssetClass
import com.wealthvault.app.domain.model.GoalCategory
import com.wealthvault.app.domain.model.InsuranceType
import com.wealthvault.app.domain.model.LiabilityType

fun AssetClass.icon(): ImageVector = when (this) {
    AssetClass.EQUITY -> Icons.Filled.BarChart
    AssetClass.INTL_EQUITY -> Icons.Filled.Public
    AssetClass.RETIREMENT -> Icons.Filled.BeachAccess
    AssetClass.DEBT -> Icons.Filled.Savings
    AssetClass.GOLD -> Icons.Filled.Diamond
    AssetClass.ESOP -> Icons.Filled.Work
    AssetClass.REAL_ESTATE -> Icons.Filled.Apartment
    AssetClass.CASH -> Icons.Filled.AccountBalanceWallet
    AssetClass.INSURANCE -> Icons.Filled.Shield
    AssetClass.ALTERNATIVE -> Icons.Filled.Category
}

fun LiabilityType.icon(): ImageVector = when (this) {
    LiabilityType.HOME_LOAN -> Icons.Filled.Home
    LiabilityType.CAR_LOAN, LiabilityType.TWO_WHEELER_LOAN -> Icons.Filled.DirectionsCar
    LiabilityType.EDUCATION_LOAN -> Icons.Filled.School
    LiabilityType.CREDIT_CARD, LiabilityType.BNPL -> Icons.Filled.CreditCard
    LiabilityType.GOLD_LOAN -> Icons.Filled.Diamond
    LiabilityType.HAND_LOAN -> Icons.Filled.Person
    else -> Icons.Filled.AccountBalance
}

fun InsuranceType.icon(): ImageVector = when {
    isHealthCover -> Icons.Filled.LocalHospital
    this == InsuranceType.MOTOR -> Icons.Filled.DirectionsCar
    this == InsuranceType.HOME -> Icons.Filled.Home
    this == InsuranceType.TERM_LIFE -> Icons.Filled.Favorite
    else -> Icons.Filled.Shield
}

fun GoalCategory.icon(): ImageVector = when (this) {
    GoalCategory.RETIREMENT -> Icons.Filled.BeachAccess
    GoalCategory.HOME -> Icons.Filled.Home
    GoalCategory.EDUCATION -> Icons.Filled.School
    GoalCategory.CAR -> Icons.Filled.DirectionsCar
    GoalCategory.EMERGENCY -> Icons.Filled.Shield
    GoalCategory.MARRIAGE -> Icons.Filled.Favorite
    GoalCategory.TRAVEL -> Icons.Filled.Public
    GoalCategory.WEALTH -> Icons.Filled.Savings
    GoalCategory.OTHER -> Icons.Filled.Category
}
