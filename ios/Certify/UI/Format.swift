import Foundation

enum Fmt {
    private static let money: NumberFormatter = {
        let f = NumberFormatter()
        f.numberStyle = .decimal
        f.groupingSeparator = " "
        f.decimalSeparator = ","
        f.maximumFractionDigits = 2
        return f
    }()

    static func rub(_ kopecks: Int?) -> String {
        guard let kopecks else { return "—" }
        return (money.string(from: NSNumber(value: Double(kopecks) / 100)) ?? "\(kopecks / 100)") + " ₽"
    }

    private static let isoFractional: ISO8601DateFormatter = {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return f
    }()

    private static let iso = ISO8601DateFormatter()

    static func parse(_ value: String?) -> Date? {
        guard let value else { return nil }
        if let d = isoFractional.date(from: value) ?? iso.date(from: value) { return d }
        let trimmed = value.replacingOccurrences(of: #"\.\d+"#, with: "", options: .regularExpression)
        return iso.date(from: trimmed)
    }

    private static let dayFormatter: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "dd.MM.yyyy"
        return f
    }()

    private static let dayTimeFormatter: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "dd.MM.yyyy HH:mm"
        return f
    }()

    private static let plainDate: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd"
        f.locale = Locale(identifier: "en_US_POSIX")
        return f
    }()

    static func date(_ value: String?) -> String {
        guard let value else { return "—" }
        if let d = plainDate.date(from: String(value.prefix(10))) { return dayFormatter.string(from: d) }
        return value
    }

    static func dateTime(_ value: String?) -> String {
        guard let d = parse(value) else { return "—" }
        return dayTimeFormatter.string(from: d)
    }

    static func isoDay(_ date: Date) -> String { plainDate.string(from: date) }

    static func plural(_ n: Int, _ one: String, _ few: String, _ many: String) -> String {
        let m10 = n % 10, m100 = n % 100
        if m10 == 1 && m100 != 11 { return one }
        if (2...4).contains(m10) && !(12...14).contains(m100) { return few }
        return many
    }

    static func remaining(_ until: String?, now: Date = Date()) -> TimeInterval? {
        guard let end = parse(until) else { return nil }
        return max(0, end.timeIntervalSince(now))
    }

    static func timer(_ interval: TimeInterval) -> String {
        let total = Int(interval)
        let h = total / 3600, m = (total % 3600) / 60, s = total % 60
        return h > 0 ? String(format: "%d:%02d", h, m) : String(format: "%d:%02d", m, s)
    }

    static func initials(_ name: String) -> String {
        let words = name.components(separatedBy: CharacterSet(charactersIn: " .-")).filter { !$0.isEmpty }
        if words.count >= 2, let a = words[0].first, let b = words[1].first { return "\(a)\(b)".uppercased() }
        return String(name.prefix(2)).uppercased()
    }

    static func kopecks(_ rubles: String) -> Int? {
        let clean = rubles.replacingOccurrences(of: " ", with: "").replacingOccurrences(of: ",", with: ".")
        guard let v = Double(clean) else { return nil }
        return Int((v * 100).rounded())
    }

    static func rating(_ value: Double?) -> String {
        guard let value else { return "—" }
        return "★ " + String(format: "%.1f", value).replacingOccurrences(of: ".", with: ",")
    }
}

enum Labels {
    static let categories: [(String, String)] = [
        ("electronics", "Электроника"), ("beauty", "Косметика"), ("sport", "Спорт"), ("clothes", "Одежда"),
        ("home", "Дом"), ("marketplace", "Маркетплейсы"), ("kids", "Детям"), ("other", "Другое"),
    ]

    static func category(_ key: String) -> String { categories.first { $0.0 == key }?.1 ?? key }

    static let dealStatus: [String: (String, Tone)] = [
        "reserved": ("Ожидает оплаты", .neutral),
        "paid": ("Деньги удерживаются", .trust),
        "completed": ("Завершена", .ink),
        "disputed": ("Спор", .danger),
        "refunded": ("Возврат", .warning),
        "cancelled": ("Отменена", .neutral),
    ]

    static let listingStatus: [String: (String, Tone)] = [
        "draft": ("Нужно решение", .warning),
        "on_check": ("На проверке", .primary),
        "active": ("В каталоге", .trust),
        "reserved": ("Забронирован", .neutral),
        "sold": ("Продан", .ink),
        "rejected": ("Отклонён", .danger),
        "withdrawn": ("Снят", .neutral),
        "expired": ("Истёк", .warning),
    ]

    static let disputeStatus: [String: (String, Tone)] = [
        "open": ("Открыт", .danger),
        "waiting_seller": ("Ждём продавца", .warning),
        "in_review": ("На разборе у модератора", .primary),
        "resolved": ("Решён", .ink),
    ]

    static let disputeReasons: [(String, String)] = [
        ("redeemed", "Код уже погашен"), ("invalid", "Код не принимают"),
        ("lower_balance", "Остаток меньше заявленного"), ("other", "Другое"),
    ]

    static func disputeReason(_ key: String) -> String { disputeReasons.first { $0.0 == key }?.1 ?? key }

    static let resolutions = ["buyer": "В пользу покупателя", "seller": "В пользу продавца", "partial": "Частичный возврат"]

    static let payoutStatus = ["pending": "Ожидает отправки", "sent": "Отправлена", "succeeded": "Зачислена", "failed": "Не прошла"]

    static let sorts: [(String, String)] = [
        ("discount", "По скидке"), ("price_asc", "Сначала дешевле"), ("price_desc", "Сначала дороже"),
        ("expiry", "Скоро сгорят"), ("new", "Новые"),
    ]

    static let safeDealSteps = [
        "Оплачиваете — деньги удерживаются, продавец их пока не получает",
        "Сразу получаете код и 72 часа, чтобы проверить его в магазине",
        "Код сработал — подтверждаете, и продавец получает деньги",
    ]
}
