package com.wealthvault.app.domain.calc

import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.merchantKey

/** Picks a category from the payee and SMS wording. The user's own rules always win. */
object TxnCategorizer {

    private fun words(vararg w: String) = Regex("""\b(?:${w.joinToString("|")})""", RegexOption.IGNORE_CASE)

    private val CARD_PAYMENT = Regex(
        """(?:payment|paid|towards).{0,40}credit\s*card|credit\s*card\s*(?:bill|payment|dues)|\bcc\s*(?:bill|payment)|\bcred\b|cred\.club|billdesk.{0,20}card""",
        RegexOption.IGNORE_CASE,
    )

    private val OUT_RULES: List<Pair<Regex, TxnCategory>> = listOf(
        words("digi\\s*gold", "digigold", "safegold", "mmtc\\s*-?\\s*pamp", "augmont", "gold\\s*(?:sip|savings|accumulation)", "jar\\s*app", "\\bjar\\b") to TxnCategory.DIGI_GOLD,
        words("zerodha", "groww", "kuvera", "coin by", "indian clearing", "iccl", "nsdl", "nps trust", "mutual fund", "\\bsip\\b", "bse ltd", "nse clearing", "upstox", "paytm money", "ppf", "sukanya", "smallcase", "angel one") to TxnCategory.INVESTMENT,
        words("atm\\b", "cash withdrawal", "cash wdl", "atw\\b", "nfs\\b") to TxnCategory.CASH,
        // travel paid from a metro / transit card's wallet (before wallets: "offline wallet of Prepaid card")
        OwnAccounts.TRANSIT to TxnCategory.TRANSPORT,
        // wallet loads: BHIM / UPI Lite top-ups and the common wallets (before shopping/bills, so "amazon pay
        // balance" or "airtel wallet" isn't taken for a purchase or a recharge)
        words(
            "upi\\s*lite", "upilite", "lite\\s*(?:top|load|add)", "wallet", "add(?:ed)?\\s*money", "load(?:ed)?\\s*money",
            "mobikwik", "freecharge", "amazon\\s*pay\\s*(?:balance|wallet)", "amazonpay\\s*balance", "apay\\s*balance",
            "phonepe\\s*wallet", "paytm\\s*wallet", "ola\\s*money", "jiomoney",
        ) to TxnCategory.WALLET,
        words("insurance", "premium", "\\blic\\b(?!\\s*housing)", "hdfc life", "icici pru", "star health", "niva bupa", "care health", "tata aia", "acko", "digit insur", "policybazaar") to TxnCategory.INSURANCE,
        words("loan interest", "interest (?:debit|charged|recovered)", "int\\.?\\s*(?:debit|recovery)", "pre-?emi") to TxnCategory.LOAN_INTEREST,
        words("home loan", "housing loan", "loan emi", "emi\\b", "nach\\b", "ecs\\b", "bajaj fin", "hdfc ltd", "lic housing") to TxnCategory.EMI,
        words("income tax", "advance tax", "self assessment", "tds\\b", "gst\\b(?!in)", "property tax", "professional tax", "challan", "incometax", "tin-?nsdl", "protean") to TxnCategory.TAXES,
        words("tata play", "tatasky", "dish tv", "d2h", "sun direct", "airtel dth", "airtel digital tv", "tactv", "netflix", "spotify", "hotstar", "prime video", "amazon prime", "youtube", "google one", "apple\\.com", "apple services", "itunes", "openai", "chatgpt", "anthropic", "claude", "perplexity", "github", "cursor", "zee5", "sonyliv", "jiocinema") to TxnCategory.SUBSCRIPTIONS,
        // utility bills, each in its own category (before food: "hotel", and before fuel: HPCL gas)
        words("electricity", "eb\\s*bill", "tneb", "tangedco", "tnpdcl", "bescom", "msedcl", "mseb", "tata\\s*power", "adani\\s*electricity",
            "cesc\\b", "bses", "kseb", "apspdcl", "apepdcl", "tsspdcl", "tgspdcl", "uppcl", "pspcl", "wbsedcl", "torrent\\s*power", "power\\s*bill") to TxnCategory.ELECTRICITY,
        words("indane", "bharat\\s*gas", "bharatgas", "hp\\s*gas", "\\blpg\\b", "gas\\s*(?:cylinder|booking|refill|bill)", "mahanagar\\s*gas", "\\bigl\\b", "adani\\s*(?:total\\s*)?gas", "gail\\s*gas", "torrent\\s*gas") to TxnCategory.GAS_BILL,
        words("act\\s*fibernet", "fibernet", "broadband", "airtel\\s*(?:xstream|fiber|broadband)", "jio\\s*fiber", "jiofiber", "air\\s*fiber", "airfiber",
            "bsnl\\s*(?:ftth|fiber|bharat\\s*fiber)", "hathway", "excitel", "tikona", "you\\s*broadband", "tata\\s*play\\s*fiber") to TxnCategory.BROADBAND,
        words("fastag") to TxnCategory.TRANSPORT,
        words("mobile\\s*recharge", "prepaid", "postpaid", "recharge", "airtel\\b", "\\bjio\\b", "vodafone", "\\bvi\\b", "\\bbsnl\\b") to TxnCategory.MOBILE_RECHARGE,
        words("swiggy", "zomato", "eatsure", "domino", "pizza", "mcdonald", "kfc", "starbucks", "cafe", "restaurant", "hotel", "bakery", "a2b", "saravana bhavan", "biryani", "burger", "chai\\b") to TxnCategory.FOOD,
        words("aavin", "milk", "country delight", "milkbasket", "heritage foods", "arokya", "hatsun") to TxnCategory.MILK,
        words("water\\s*can", "can\\s*water", "bisleri", "aquafina", "kinley", "drinking\\s*water", "mineral\\s*water", "packaged\\s*water", "20\\s*l(?:itre|tr)?\\s*can") to TxnCategory.CAN_WATER,
        words("bike\\s*service", "two[\\s-]*wheeler\\s*(?:service|repair|spares)", "bike\\s*repair", "hero\\s*motocorp", "honda\\s*motorcycle", "tvs\\s*motor", "bajaj\\s*auto", "royal\\s*enfield", "yamaha", "suzuki\\s*motorcycle", "ather\\s*energy", "ola\\s*electric") to TxnCategory.BIKE_MAINTENANCE,
        words("car\\s*service", "car\\s*repair", "gomechanic", "go\\s*mechanic", "bosch\\s*car", "maruti\\s*(?:service|suzuki\\s*arena|nexa)", "nexa\\s*service", "hyundai\\s*service", "toyota\\s*service", "kia\\s*service", "mahindra\\s*service", "tata\\s*motors", "tyres?\\b", "wheel\\s*alignment", "puncture", "car\\s*accessor", "body\\s*shop") to TxnCategory.CAR_MAINTENANCE,
        words("car\\s*wash", "carwash", "car\\s*clean", "car\\s*spa", "detailing") to TxnCategory.CAR_CLEANING,
        words("bigbasket", "blinkit", "zepto", "instamart", "dmart", "d mart", "jiomart", "more retail", "reliance fresh", "supermarket", "grocer", "vegetable", "kirana") to TxnCategory.GROCERIES,
        words("amazon", "flipkart", "myntra", "ajio", "meesho", "nykaa", "tata cliq", "firstcry", "snapdeal", "shopsy", "purplle", "lenskart") to TxnCategory.ECOMMERCE,
        words("croma", "reliance digital", "decathlon", "ikea", "lifestyle", "westside", "trends", "pantaloons", "max fashion", "zudio") to TxnCategory.SHOPPING,
        words("petrol", "fuel", "hpcl", "bpcl", "iocl", "indian oil", "indianoil", "bharat petroleum", "hp pay", "shell\\b", "nayara") to TxnCategory.FUEL,
        words("uber", "\\bola\\b", "rapido", "metro", "fastag", "parking", "toll\\b", "namma yatri", "\\bbus\\b", "auto\\b", "mtc\\b", "bmtc") to TxnCategory.TRANSPORT,
        words("irctc", "redbus", "makemytrip", "goibibo", "indigo", "air india", "akasa", "spicejet", "cleartrip", "yatra", "oyo", "airbnb", "booking\\.com", "agoda", "resort", "holiday") to TxnCategory.TRAVEL,
        words("airtel", "jio", "vodafone", "\\bvi\\b", "bsnl", "act fibernet", "hathway", "tata play", "tatasky", "dish tv", "sun direct", "electricity", "tneb", "tangedco", "tnpdcl", "bescom", "msedcl", "indane", "bharat gas", "hp gas", "water", "broadband", "recharge", "bill pay", "bbps") to TxnCategory.BILLS,
        words("maintenance", "mygate", "adda", "apnacomplex", "association", "society", "plumber", "electrician", "carpenter", "pest control", "urban company.{0,20}(?:repair|clean)") to TxnCategory.HOME_MAINTENANCE,
        words("rent\\b", "rental", "nobroker", "house rent") to TxnCategory.HOME,
        words("hospital", "clinic", "pharma", "medical", "apollo", "medplus", "1mg", "pharmeasy", "netmeds", "diagnostic", "labs?\\b", "dental", "practo") to TxnCategory.HEALTH,
        words("school", "college", "fees", "tuition", "daycare", "creche", "udemy", "coursera", "byju", "unacademy", "books") to TxnCategory.EDUCATION,
        words("bookmyshow", "pvr", "inox", "cinema", "movie", "district", "steam", "playstation") to TxnCategory.ENTERTAINMENT,
        words("salon", "saloon", "spa\\b", "naturals", "green trends", "urban company", "gym\\b", "cult\\b") to TxnCategory.PERSONAL,
    )

    private val IN_RULES: List<Pair<Regex, TxnCategory>> = listOf(
        words("bonus", "incentive", "variable pay", "performance pay") to TxnCategory.BONUS,
        words("salary", "\\bsal\\b", "payroll", "sal for", "salary for") to TxnCategory.SALARY,
        words("income tax refund", "it refund", "tax refund", "cpc", "itdtax", "refund.{0,20}income tax") to TxnCategory.TAX_REFUND,
        words("rent received", "rent from", "rental income") to TxnCategory.RENTAL,
        words("interest", "int\\.?\\s*pd", "int\\.?\\s*cr", "\\bint\\b") to TxnCategory.INTEREST,
        words("dividend", "\\bdiv\\b", "ach.{0,10}div") to TxnCategory.DIVIDEND,
        words("refund", "reversal", "reversed", "cashback", "chargeback", "upi\\s*lite", "wallet") to TxnCategory.REFUND,
        words("zerodha", "groww", "kuvera", "redemption", "indian clearing", "iccl", "mutual fund") to TxnCategory.INVESTMENT_PROCEEDS,
    )

    fun categorize(
        direction: TxnDirection,
        text: String,
        merchant: String?,
        rules: Map<String, TxnCategory> = emptyMap(),
    ): TxnCategory {
        merchant?.let { m -> rules[merchantKey(m)]?.let { return it } }
        val hay = listOfNotNull(merchant, text).joinToString(" ")
        return if (direction == TxnDirection.OUT) {
            if (CARD_PAYMENT.containsMatchIn(text) && !Regex("""\bspent\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)) return TxnCategory.CARD_PAYMENT
            OUT_RULES.firstOrNull { it.first.containsMatchIn(hay) }?.second ?: TxnCategory.OTHER
        } else {
            IN_RULES.firstOrNull { it.first.containsMatchIn(hay) }?.second ?: TxnCategory.OTHER_INCOME
        }
    }

    /** A payment matched to one of the user's regular bills takes that bill's category. */
    fun fromBill(c: ExpenseCategory): TxnCategory = when (c) {
        ExpenseCategory.HOME_LOAN, ExpenseCategory.LOAN_EMI -> TxnCategory.EMI
        ExpenseCategory.RENT -> TxnCategory.HOME
        ExpenseCategory.MAINTENANCE, ExpenseCategory.DOMESTIC_HELP -> TxnCategory.HOME_MAINTENANCE
        ExpenseCategory.PROPERTY_TAX -> TxnCategory.TAXES
        ExpenseCategory.CAR_CLEANING -> TxnCategory.CAR_CLEANING
        ExpenseCategory.MILK -> TxnCategory.MILK
        ExpenseCategory.CAN_WATER -> TxnCategory.CAN_WATER
        ExpenseCategory.ELECTRICITY -> TxnCategory.ELECTRICITY
        ExpenseCategory.MOBILE, ExpenseCategory.MOBILE_PREPAID -> TxnCategory.MOBILE_RECHARGE
        ExpenseCategory.INTERNET_MOBILE -> TxnCategory.BROADBAND
        ExpenseCategory.GAS -> TxnCategory.GAS_BILL
        ExpenseCategory.DTH, ExpenseCategory.AI_SUBSCRIPTION, ExpenseCategory.SUBSCRIPTION -> TxnCategory.SUBSCRIPTIONS
        ExpenseCategory.INSURANCE -> TxnCategory.INSURANCE
        ExpenseCategory.SCHOOL_FEES -> TxnCategory.EDUCATION
        ExpenseCategory.OTHER -> TxnCategory.OTHER
    }
}
