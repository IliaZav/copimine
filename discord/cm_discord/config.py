"""Owner-only configuration. Never include a token in diagnostics."""
import os
import re
from dataclasses import dataclass, field
from pathlib import Path

PROFILES = ("voice", "guide", "desk")


class ConfigError(ValueError):
    pass


def snowflake(value, field):
    if not re.fullmatch(r"[1-9][0-9]{16,19}", value) or int(value) >= 1 << 64:
        raise ConfigError(f"{field}: нужен корректный ID Discord.")
    return int(value)


@dataclass(frozen=True)
class Settings:
    profile: str
    guild_id: int
    application_id: int
    token: str = field(repr=False)
    channel_id: int | None = None
    state: Path | None = None
    poll_seconds: int = 60
    sync: bool = False

    @classmethod
    def read(cls, profile, env=None):
        env = os.environ if env is None else env
        if profile not in PROFILES:
            raise ConfigError("Неизвестный профиль.")
        def get(name, default=""):
            return env.get("COPIMINE_DISCORD_" + name, default)
        guild = snowflake(get("GUILD_ID"), "GUILD_ID")
        app = snowflake(get("APPLICATION_ID"), "APPLICATION_ID")
        raw, creds = get("TOKEN"), env.get("CREDENTIALS_DIRECTORY")
        if creds:
            if raw or not Path(creds).is_absolute():
                raise ConfigError("Настройте только один источник токена: LoadCredential.")
            try:
                with (Path(creds) / "discord-token").open("rb") as f:
                    data = f.read(513)
                raw = data.decode("ascii").removesuffix("\n").removesuffix("\r") if len(data) <= 512 else ""
            except (OSError, UnicodeError):
                raise ConfigError("Не читается системный файл с токеном.") from None
        if not re.fullmatch(r"[a-zA-Z0-9_.-]{1,256}", raw):
            raise ConfigError("Токен отсутствует или некорректен.")
        chan, path = get("CHANNEL_ID"), get("STATE")
        if (chan or path) and profile != "voice":
            raise ConfigError("Канал публикаций доступен только профилю voice.")
        if bool(chan) != bool(path) or (path and not Path(path).is_absolute()):
            raise ConfigError("CHANNEL_ID и абсолютный STATE должны быть указаны вместе.")
        sync, poll = get("SYNC_COMMANDS", "0"), get("POLL_SECONDS", "60")
        if sync not in ("0", "1") or not re.fullmatch(r"[0-9]{2,3}", poll) or not 30 <= int(poll) <= 900:
            raise ConfigError("SYNC_COMMANDS: 0/1; POLL_SECONDS: 30–900.")
        return cls(profile, guild, app, raw, snowflake(chan, "CHANNEL_ID") if chan else None,
                   Path(path) if path else None, int(poll), sync == "1")
