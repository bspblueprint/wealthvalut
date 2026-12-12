package com.wealthvault.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.wealthvault.app.MainActivity
import com.wealthvault.app.R
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.data.prefs.AppSettings
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.SummaryProvider
import com.wealthvault.app.domain.calc.RingMetrics
import com.wealthvault.app.domain.calc.CashFlow
import com.wealthvault.app.domain.calc.MonthFlow
import com.wealthvault.app.domain.calc.Upcoming
import com.wealthvault.app.domain.calc.UpcomingEvent
import com.wealthvault.app.data.repo.FinanceRepository
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

/** Large 4×2 widget: rings + net worth, assets, liabilities and ring legend. */
class NetWorthRingsWidget : RingsWidgetBase()

/** Small 2×2 widget: rings with net worth in the centre. */
class NetWorthRingsSmallWidget : RingsWidgetBase()

/** 4×2: the next payments due (bills, EMIs, recharges, premiums, SIPs). */
class UpcomingWidget : RingsWidgetBase()

/** 4×2: income vs expenses for the last 6 months, plus this month so far. */
class CashFlowWidget : RingsWidgetBase()

abstract class RingsWidgetBase : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = refresh(context)

    private fun refresh(context: Context) {
        MidnightRefresh.schedule(context.applicationContext)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java).widgetRenderer().updateAll()
            } finally {
                pending.finish()
            }
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun widgetRenderer(): WidgetRenderer
}

@Singleton
class WidgetRenderer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val summaryProvider: SummaryProvider,
    private val settings: SettingsStore,
    private val repo: FinanceRepository,
) {
    /** Everything the widgets show, computed once per change. */
    private data class Snapshot(
        val rings: RingMetrics,
        val st: AppSettings,
        val upcoming: List<UpcomingEvent>,
        val trend: List<MonthFlow>,
        /** The next 10 payments with type and last payment, for the upcoming widget's list. */
        val lines: List<com.wealthvault.app.domain.calc.UpcomingLine>,
    )

    private val snapshots = combine(
        summaryProvider.summary, settings.settings, repo.transactionsFlow, repo.expensesFlow, repo.expensePaymentsFlow,
    ) { s, st, txns, expenses, payments ->
        val today = LocalDate.now()
        val up = Upcoming.build(s.upcoming, expenses, payments, today, txns = txns)
        Snapshot(
            RingMetrics.from(s, st.monthlyExpense), st, up,
            CashFlow.trend(txns, YearMonth.from(today), 6),
            com.wealthvault.app.domain.calc.UpcomingLines.build(up, expenses, payments),
        )
    }
    private val manager get() = AppWidgetManager.getInstance(context)

    private fun ids(cls: Class<*>): IntArray = manager.getAppWidgetIds(ComponentName(context, cls))

    fun hasWidgets(): Boolean = listOf(NetWorthRingsWidget::class.java, NetWorthRingsSmallWidget::class.java, UpcomingWidget::class.java, CashFlowWidget::class.java)
        .any { ids(it).isNotEmpty() }

    /** Rows for the upcoming widget's scrolling list (read by [UpcomingWidgetService]), and whether amounts show. */
    suspend fun upcomingRows(): Pair<List<com.wealthvault.app.domain.calc.UpcomingLine>, Boolean> =
        snapshots.first().let { it.lines to amountsShown(it.st) }

    /** One-shot refresh (system update, resize, or first placement). */
    suspend fun updateAll() {
        if (!hasWidgets()) return
        render(snapshots.first())
    }

    /** Keeps widgets in sync with every data change while the app process is alive. */
    @OptIn(FlowPreview::class)
    suspend fun observe() {
        snapshots.debounce(1_000).collect { if (hasWidgets()) render(it) }
    }

    private fun render(snap: Snapshot) {
        renderRings(snap.rings, snap.st)
        renderUpcoming(snap)
        renderCashFlow(snap)
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun amountsShown(st: AppSettings) = st.widgetShowAmounts && !st.hideAmounts

    private fun renderUpcoming(snap: Snapshot) {
        val ids = ids(UpcomingWidget::class.java).takeIf { it.isNotEmpty() } ?: return
        val show = amountsShown(snap.st)
        val today = LocalDate.now()
        val v = RemoteViews(context.packageName, R.layout.widget_upcoming)
        val totals = com.wealthvault.app.domain.calc.UpcomingLines.totals(snap.upcoming, today)
        v.setTextViewText(R.id.up_title, "UPCOMING PAYMENTS" + if (totals.isNotEmpty()) " · NEXT 30 DAYS" else "")
        // "● Spend ₹45K   ● Invest ₹20K   ● Gold ₹5K   ● In ₹1.2L", each dot in its colour
        val line = android.text.SpannableStringBuilder()
        listOf(
            com.wealthvault.app.domain.calc.PayTone.SPEND to "Spend", com.wealthvault.app.domain.calc.PayTone.INVEST to "Invest",
            com.wealthvault.app.domain.calc.PayTone.GOLD to "Gold", com.wealthvault.app.domain.calc.PayTone.INCOMING to "In",
        ).forEach { (tone, label) ->
            val amt = totals[tone] ?: return@forEach
            if (line.isNotEmpty()) line.append("   ")
            val dot = line.length
            line.append("● ")
            line.setSpan(android.text.style.ForegroundColorSpan(toneColor(tone)), dot, dot + 1, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            line.append(label).append(' ')
            val at = line.length
            line.append(if (show) (if (tone == com.wealthvault.app.domain.calc.PayTone.INCOMING) "+" else "") + Money.compact(amt) else "•••")
            line.setSpan(android.text.style.ForegroundColorSpan(toneColor(tone)), at, line.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        v.setTextViewText(R.id.up_totals, line)
        v.setViewVisibility(R.id.up_totals, if (line.isEmpty()) View.GONE else View.VISIBLE)
        // a scrolling list of the next 10 (bills, recharges, premiums, EMIs…) with type and last payment
        v.setRemoteAdapter(R.id.up_list, Intent(context, UpcomingWidgetService::class.java))
        v.setEmptyView(R.id.up_list, R.id.up_empty)
        v.setPendingIntentTemplate(
            R.id.up_list,
            PendingIntent.getActivity(
                context, 1, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        // the rest of this widget (title, totals) opens the bills too
        v.setOnClickPendingIntent(
            R.id.widget_root,
            PendingIntent.getActivity(
                context, 2,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(com.wealthvault.app.ui.money.MoneyNav.EXTRA_OPEN, com.wealthvault.app.ui.money.MoneyNav.Target.BILLS.name),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        ids.forEach { manager.updateAppWidget(it, v) }
        manager.notifyAppWidgetViewDataChanged(ids, R.id.up_list)
    }

    private fun renderCashFlow(snap: Snapshot) {
        val ids = ids(CashFlowWidget::class.java).takeIf { it.isNotEmpty() } ?: return
        val show = amountsShown(snap.st)
        val density = context.resources.displayMetrics.density
        val v = RemoteViews(context.packageName, R.layout.widget_cashflow)
        val now = snap.trend.lastOrNull()
        v.setTextViewText(
            R.id.cf_summary,
            if (now == null) "—"
            else if (show) "This month  In ${Money.compact(now.income)}  ·  Out ${Money.compact(now.spend)}"
            else "This month  In ₹ •••  ·  Out ₹ •••",
        )
        // bars only show proportions, so they're fine even with amounts hidden
        v.setImageViewBitmap(R.id.cf_chart, CashFlowBitmap.draw((300 * density).toInt(), (90 * density).toInt(), snap.trend, density))
        v.setOnClickPendingIntent(R.id.widget_root, openAppIntent())
        ids.forEach { manager.updateAppWidget(it, v) }
    }

    private fun renderRings(m: RingMetrics, st: AppSettings) {
        val showAmounts = st.widgetShowAmounts && !st.hideAmounts
        fun amt(v: Double) = if (showAmounts) Money.compact(v) else "₹ •••"
        val fractions = m.rings.map { it.fraction.toFloat() }
        val openApp = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val density = context.resources.displayMetrics.density
        val updated = "NET WORTH · " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())

        ids(NetWorthRingsWidget::class.java).takeIf { it.isNotEmpty() }?.let { ids ->
            val size = (128 * density).toInt()
            val bmp = RingBitmap.draw(size, fractions, strokePx = 15 * density, gapPx = 3 * density)
            val v = RemoteViews(context.packageName, R.layout.widget_rings_large)
            v.setImageViewBitmap(R.id.rings, bmp)
            v.setTextViewText(R.id.net_worth, amt(m.netWorth))
            v.setTextViewText(R.id.totals, "Assets ${amt(m.totalAssets)}\nLiabilities ${amt(m.totalLiabilities)}")
            val rows = listOf(R.id.ring1, R.id.ring2, R.id.ring3)
            rows.forEachIndexed { i, rowId ->
                val ring = m.rings.getOrNull(i)
                if (ring == null) v.setViewVisibility(rowId, View.GONE)
                else {
                    v.setViewVisibility(rowId, View.VISIBLE)
                    v.setTextViewText(rowId, "${ring.label}  ${ring.caption}")
                }
            }
            v.setTextViewText(R.id.updated, updated)
            v.setOnClickPendingIntent(R.id.widget_root, openApp)
            ids.forEach { manager.updateAppWidget(it, v) }
        }

        ids(NetWorthRingsSmallWidget::class.java).takeIf { it.isNotEmpty() }?.let { ids ->
            val size = (140 * density).toInt()
            val bmp = RingBitmap.draw(size, fractions, strokePx = 12 * density, gapPx = 2.5f * density)
            val v = RemoteViews(context.packageName, R.layout.widget_rings_small)
            v.setImageViewBitmap(R.id.rings, bmp)
            v.setTextViewText(R.id.net_worth, amt(m.netWorth))
            v.setOnClickPendingIntent(R.id.widget_root, openApp)
            ids.forEach { manager.updateAppWidget(it, v) }
        }
    }
}

private val WIDGET_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val WEEKDAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)

/** Widget colours on black: spending red, investing green, gold, money coming in mint, notes grey. */
internal fun toneColor(t: com.wealthvault.app.domain.calc.PayTone): Int = when (t) {
    com.wealthvault.app.domain.calc.PayTone.SPEND -> 0xFFFF6B6B.toInt()
    com.wealthvault.app.domain.calc.PayTone.INVEST -> 0xFF34D399.toInt()
    com.wealthvault.app.domain.calc.PayTone.GOLD -> 0xFFF5C542.toInt()
    com.wealthvault.app.domain.calc.PayTone.INCOMING -> 0xFF6EE7B7.toInt()
    com.wealthvault.app.domain.calc.PayTone.INFO -> 0xB3FFFFFF.toInt()
}

/** Feeds the upcoming widget's list: up to 10 rows, each with date, name, type · last paid, and amount. */
class UpcomingWidgetService : android.widget.RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): android.widget.RemoteViewsService.RemoteViewsFactory = Factory(applicationContext)

    private class Factory(private val context: Context) : android.widget.RemoteViewsService.RemoteViewsFactory {
        private var rows: List<com.wealthvault.app.domain.calc.UpcomingLine> = emptyList()
        private var show = false

        override fun onCreate() {}
        override fun onDestroy() {}

        override fun onDataSetChanged() {
            // runs on a binder thread: blocking here is how Android expects the list to load
            val r = runCatching {
                kotlinx.coroutines.runBlocking {
                    EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java).widgetRenderer().upcomingRows()
                }
            }.getOrNull()
            rows = r?.first.orEmpty()
            show = r?.second ?: false
        }

        override fun getCount() = rows.size
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int) = position.toLong()
        override fun hasStableIds() = false
        override fun getLoadingView(): RemoteViews? = null

        override fun getViewAt(position: Int): RemoteViews {
            val v = RemoteViews(context.packageName, R.layout.widget_upcoming_row)
            val e = rows.getOrNull(position) ?: return v
            val today = LocalDate.now()
            val days = java.time.temporal.ChronoUnit.DAYS.between(today, e.date)
            val color = toneColor(e.tone)
            v.setTextViewText(R.id.up_when, if (days <= 1) Upcoming.whenLabel(e.date, today) else WIDGET_DATE.format(e.date))
            v.setTextColor(R.id.up_when, when { days <= 1 -> 0xFFFFC857.toInt(); days <= 7 -> 0xE6FFFFFF.toInt(); else -> 0xB3FFFFFF.toInt() })
            v.setTextViewText(R.id.up_when2, if (days <= 1) WEEKDAY.format(e.date) else "in $days days")
            // due today or tomorrow: a soft highlight behind the row
            v.setInt(R.id.up_row, "setBackgroundResource", if (days <= 1) R.drawable.widget_row_today else R.drawable.widget_row_plain)
            v.setInt(R.id.up_bar, "setColorFilter", color)
            v.setTextViewText(R.id.up_name, e.title)
            val last = e.lastPaidOn?.let { d ->
                "last paid " + (e.lastPaidAmount?.let { if (show) Money.compact(it) + " " else "" } ?: "") + WIDGET_DATE.format(d)
            }
            val detail = android.text.SpannableStringBuilder(e.type)
            detail.setSpan(android.text.style.ForegroundColorSpan(color), 0, detail.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (last != null) detail.append(" · ").append(last)
            v.setTextViewText(R.id.up_detail, detail)
            val sign = if (e.tone == com.wealthvault.app.domain.calc.PayTone.INCOMING) "+" else ""
            v.setTextViewText(R.id.up_amt, e.amount?.let { if (show) sign + Money.compact(it) else "•••" } ?: "")
            v.setTextColor(R.id.up_amt, color)
            // tapping a payment opens Money › Bills
            v.setOnClickFillInIntent(R.id.up_row, Intent().putExtra(com.wealthvault.app.ui.money.MoneyNav.EXTRA_OPEN, com.wealthvault.app.ui.money.MoneyNav.Target.BILLS.name))
            return v
        }
    }
}
