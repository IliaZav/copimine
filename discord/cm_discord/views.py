import re
from dataclasses import dataclass

from .public import SITE, Unavailable

PHASE = {
    "IDLE": ("Новый цикл пока не открыт", "Анонс появится на сайте и у трибуны."),
    "APPLICATIONS": ("Приём заявок", "Подать заявку можно у предвыборной трибуны в Minecraft."),
    "REVIEW": ("Проверка заявок", "Дождитесь решения комиссии."),
    "CAMPAIGN": ("Предвыборная кампания", "Программы кандидатов опубликованы на сайте."),
    "DEBATES": ("Дебаты", "Задайте вопросы кандидатам в игре. Голосование ещё не открыто."),
    "VOTING": ("Голосование открыто", "Откройте меню выборов у трибуны в Minecraft."),
    "SECOND_ROUND": ("Второй тур", "Голосуйте у трибуны. В бюллетене кандидаты, прошедшие во второй тур."),
    "COUNTING": ("Результат на проверке", "Новый президент вступит в должность только после решения комиссии."),
    "PRESIDENT": ("Результат утверждён", "Решения президента публикуются на сайте."),
}
RANK = {phase: i for i, phase in enumerate(PHASE)}


def link(path):
    return f"<{SITE}{path}>"


def nat(x, limit=9_007_199_254_740_991):
    return x if type(x) is int and 0 <= x <= limit else None


@dataclass(frozen=True)
class Civic:
    cycle: int
    round: int
    phase: str
    president: str = ""
    end: int | None = None
    annulled: tuple[tuple[int, int], ...] = ()
    laws: tuple[tuple[int, str], ...] = ()

    @classmethod
    def parse(cls, raw):
        phase = raw.get("phase")
        cycle, rnd = (nat(raw.get(k), 2_147_483_647) for k in ("cycle", "round"))
        if not isinstance(phase, str) or phase not in PHASE or cycle is None or not rnd:
            raise Unavailable()
        president = ""
        if phase == "PRESIDENT":
            president = raw.get("president")
            if not isinstance(president, str) or not re.fullmatch(r"[a-zA-Z0-9_]{1,32}", president):
                raise Unavailable()
        history = raw.get("history")
        annulled = []
        if isinstance(history, list):
            for row in history[:100]:
                if type(row) is dict and row.get("outcome") == "ANNULLED":
                    past, past_round = (nat(row.get(k), 2_147_483_647) for k in ("cycle", "round"))
                    if past is not None and past < cycle and past_round:
                        annulled.append((past, past_round))
        end = nat(raw.get("termEnd"), 253_402_300_799_999) if president else None
        laws = []
        if president and isinstance(raw.get("mandates"), list):
            for row in raw["mandates"][:5]:
                if type(row) is not dict or row.get("status", "PUBLISHED") != "PUBLISHED":
                    continue
                stamp = nat(row.get("createdAt"), 253_402_300_799_999)
                title = row.get("title")
                if not stamp or not isinstance(title, str) or not 1 <= len(title) <= 100:
                    continue
                # Only a plain-text heading. Keep mentions, links, markdown and the full text off Discord.
                clean = "".join(c if c.isalnum() or c in " №,()—–-" else " " for c in title)
                clean = " ".join(clean.split())
                if clean:
                    laws.append((stamp, clean))
        return cls(cycle, rnd, phase, president, end or None, tuple(annulled), tuple(sorted(set(laws))))

    def text(self):
        title, instructions = PHASE[self.phase]
        stage = "Выборы CopiMine" if self.phase == "IDLE" else f"Цикл {self.cycle} · тур {self.round}"
        lines = [f"**{title}**", stage, instructions]
        if self.president:
            lines.append(f"Президент: `{self.president}`")
        if self.end:
            lines.append(f"Срок до <t:{self.end // 1000}:f>.")
        if self.laws:
            lines.append("**Опубликованные законы**")
            lines.extend("• " + title for _, title in self.laws)
        return "\n".join([*lines, link("/elections")])

    def result(self):
        if self.phase == "PRESIDENT":
            return self.text()
        text = "Новый итог проверяет комиссия." if self.phase == "COUNTING" else "Текущего утверждённого итога нет. Завершённые туры есть в публичном реестре."
        return text + "\n" + link("/elections")


def status_text(raw):
    if raw.get("online") is False:
        return f"**Статус недоступен.** Сайт не получил подтверждение игрового сервера.\n{link('/status')}"
    count, capacity = (nat(raw.get(k)) for k in ("players", "maxPlayers"))
    version = raw.get("version")
    if raw.get("online") is not True or count is None or not capacity or not isinstance(version, str) or not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9.+_-]{0,23}", version):
        raise Unavailable()
    flags = " · ".join(f"{word}: {'да' if raw.get(key) is True else 'не подтверждено'}"
                       for word, key in (("карта", "map"), ("банк", "bank"), ("смена скина", "skin")))
    return f"**CopiMine в сети** · {count}/{capacity} игроков · Minecraft `{version}`\n{flags}\n{link('/status')} · {link('/play')}"


def shop_text(raw):
    rows = raw.get("catalog") if isinstance(raw, dict) else None
    info = "Число предложений CM сейчас не подтверждено."
    if isinstance(rows, list) and len(rows) <= 300:
        ids = {x["id"] for x in rows if type(x) is dict and x.get("currency") == "CM"
               and x.get("enabled", True) is True and isinstance(x.get("id"), str)
               and re.fullmatch(r"[a-z0-9_.-]{1,96}", x["id"]) and nat(x.get("price")) is not None}
        info = f"Предложений CM: {len(ids)}."
    return f"**Лавка АР** · {link('/shop')}\n**Магазин CM** · {link('/donate')}\n{info}\nПокупки, баланс и выдача не доступны через Discord."


GUIDE = {
    "вход": f"Сборка, адрес и привязка аккаунта · {link('/play')}",
    "мир": f"Карта мира · {link('/map')}",
    "банк": f"Ваш баланс и переводы видны после входа · {link('/account/bank')}\nВ игре используйте банковский терминал.",
    "скин": f"Настройка скина в личном кабинете · {link('/account/skin')}",
    "алхимия": f"Алхимия работает в игре. Ищите лабораторные блоки.\n{link('/play')} · {link('/support')}",
    "подземелья": f"Подземелья запускаются в игре. Discord не открывает зоны и не выдаёт награды.\n{link('/play')} · {link('/support')}",
    "фотокарты": f"Бот не принимает фото. Информация о доступности фотокарт — в игре или в справке сервера.\n{link('/play')} · {link('/support')}",
}

SUPPORT = {
    "помощь": f"**Техническая помощь** · {link('/support')}\nВойдите на сайте и выберите «Техподдержка».",
    "жалоба": f"**Жалоба** · {link('/support')}\nВойдите на сайте и выберите «Жалоба». Не отправляйте текст жалобы, личные данные или доказательства в Discord.",
    "апелляция": f"**Апелляция** · {link('/support')}\nВойдите на сайте и выберите «Апелляция». Номер дела укажите на сайте, не в Discord.",
}
