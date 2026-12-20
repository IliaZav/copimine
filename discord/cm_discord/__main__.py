import argparse
import logging
import os

import discord
from aiohttp import ClientError
from .bot import CopiBot
from .config import PROFILES, ConfigError, Settings


def main():
    parser = argparse.ArgumentParser(description="Игровые боты CopiMine для Discord.")
    parser.add_argument("profile", choices=PROFILES)
    parser.add_argument("--check-config", action="store_true", help="проверить настройки без сети")
    args = parser.parse_args()
    os.umask(0o077)
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(name)s: %(message)s")
    logging.getLogger("discord").setLevel(logging.ERROR)
    logging.getLogger("discord.webhook").setLevel(logging.CRITICAL)
    log = logging.getLogger("copimine.discord")
    try:
        settings = Settings.read(args.profile)
        if args.check_config:
            log.info("Настройки профиля %s проверены; сеть не использовалась.", args.profile)
            return 0
        CopiBot(settings).run(settings.token, log_handler=None)
        return 0
    except ConfigError as exc:
        log.error("%s", exc)
        return 78
    except discord.LoginFailure:
        log.error("Discord отклонил токен приложения.")
        return 78
    except (discord.DiscordException, ClientError, OSError):
        log.error("Соединение с Discord не установлено или завершено.")
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
