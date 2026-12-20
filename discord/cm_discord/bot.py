"""Guild-only slash commands and optional civic notices; no chat or DM intake."""
import asyncio
import logging
import sqlite3

import discord
from discord import app_commands

from .config import ConfigError
from .notify import Announcements
from .public import PublicSite, Unavailable
from .views import Civic, GUIDE, SUPPORT, link, shop_text, status_text

log = logging.getLogger("copimine.discord")
NONE = discord.AllowedMentions.none()


class WrongTarget(RuntimeError):
    pass


class GuildTree(app_commands.CommandTree):
    async def interaction_check(self, interaction, /):
        return interaction.guild_id == self.client.settings.guild_id

    async def on_error(self, interaction, error, /):
        log.warning("Команда не выполнена (%s).", type(error).__name__)
        text = f"Команда сейчас недоступна. Справка CopiMine: {link('/play')}"
        try:
            if interaction.response.is_done():
                await interaction.edit_original_response(content=text, allowed_mentions=NONE)
            else:
                await reply(interaction, text)
        except (discord.HTTPException, discord.RateLimited, OSError):
            pass


async def reply(interaction, text):
    await interaction.response.send_message(text, ephemeral=True, allowed_mentions=NONE, suppress_embeds=True)


def static(text):
    async def handler(interaction: discord.Interaction):
        await reply(interaction, text)
    return handler


class CopiBot(discord.Client):
    def __init__(self, settings):
        intents = discord.Intents.none()
        intents.guilds = True
        super().__init__(intents=intents, allowed_mentions=NONE, max_ratelimit_timeout=60)
        self.settings = settings
        self.guild_target = discord.Object(id=settings.guild_id)
        self.public = PublicSite()
        self.store = Announcements(settings.state) if settings.state is not None else None
        self.worker = None
        self.tree = GuildTree(self)
        self.add_commands()

    async def setup_hook(self):
        if self.application_id != self.settings.application_id:
            raise ConfigError("Токен принадлежит другому приложению: проверьте APPLICATION_ID.")
        if self.application is not None and self.application.interactions_endpoint_url:
            raise ConfigError("Оставьте Interactions Endpoint URL пустым для Gateway.")
        if self.settings.sync:
            await self.tree.sync(guild=self.guild_target)
            log.info("Команды профиля %s синхронизированы в одном сервере.", self.settings.profile)
        await self.public.__aenter__()

    async def on_ready(self):
        if self.store is not None and self.worker is None:
            self.worker = asyncio.create_task(self.poll(), name="civic-announcements")
        if self.get_guild(self.settings.guild_id) is None:
            log.warning("Приложение не видит настроенный сервер.")
        else:
            log.info("Подключён профиль %s.", self.settings.profile)

    async def close(self):
        if self.worker is not None:
            self.worker.cancel()
            await asyncio.gather(self.worker, return_exceptions=True)
            self.worker = None
        await self.public.__aexit__()
        await super().close()

    async def verified_channel(self):
        guild = self.get_guild(self.settings.guild_id)
        channel_id = self.settings.channel_id
        if guild is None or guild.unavailable or guild.me is None or channel_id is None:
            raise WrongTarget()
        channel = await self.fetch_channel(channel_id)
        if not isinstance(channel, discord.TextChannel) or channel.type != discord.ChannelType.text \
                or channel.id != channel_id or channel.guild.id != guild.id:
            raise WrongTarget()
        perms = channel.permissions_for(guild.me)
        if perms.administrator or not (perms.view_channel and perms.send_messages):
            raise WrongTarget()
        return channel

    async def announce_once(self, public):
        if self.store is None:
            return False
        state = Civic.parse(await public.get("elections"))
        channel = await self.verified_channel()
        notice = await asyncio.to_thread(self.store.claim, self.settings.guild_id, channel.id, state)
        if notice is None:
            return False
        # The library sends enforce_nonce. The already-durable claim covers restart.
        await channel.send(notice.text, nonce=notice.nonce, allowed_mentions=NONE, suppress_embeds=True)
        return True

    async def poll(self):
        failures = 0
        while not self.is_closed():
            await self.wait_until_ready()
            delay = self.settings.poll_seconds
            try:
                if await self.announce_once(self.public):
                    log.info("Обновление выборов опубликовано.")
                failures = 0
            except (WrongTarget, Unavailable, sqlite3.Error, discord.HTTPException, discord.RateLimited, OSError) as exc:
                failures += 1
                delay = min(max(delay, 600), delay * (2 ** min(failures, 5)))
                if isinstance(exc, discord.RateLimited):
                    delay = max(delay, exc.retry_after)
                if failures in (1, 5, 15):
                    log.warning("Лента приостановлена (%s).", type(exc).__name__)
            await asyncio.sleep(delay)

    async def live(self, interaction, kind, render, route, fallback=None):
        await interaction.response.defer(ephemeral=True, thinking=True)
        try:
            text = render(await self.public.get(kind))
        except Unavailable:
            text = fallback or f"Актуальные данные сейчас недоступны. Проверьте сайт: {link(route)}"
        await interaction.edit_original_response(content=text, allowed_mentions=NONE)

    def add_commands(self):
        guild = self.guild_target
        add = self.tree.command
        if self.settings.profile == "voice":
            @add(name="выборы", description="Текущий этап выборов CopiMine", guild=guild)
            async def elections(interaction: discord.Interaction):
                await self.live(interaction, "elections", lambda raw: Civic.parse(raw).text(), "/elections")

            @add(name="итоги", description="Официальный итог и ссылка на реестр", guild=guild)
            async def results(interaction: discord.Interaction):
                await self.live(interaction, "elections", lambda raw: Civic.parse(raw).result(), "/elections")

            add(name="как-голосовать", description="Где подать заявку или проголосовать", guild=guild)(
                static(f"Выборы проходят в Minecraft. Откройте меню трибуны у спавна.\nТекущий этап: {link('/elections')}"))
        elif self.settings.profile == "guide":
            @add(name="сервер", description="Онлайн Minecraft и доступность игровых сервисов", guild=guild)
            async def server(interaction: discord.Interaction):
                await self.live(interaction, "status", status_text, "/status")

            @add(name="лавка", description="Лавка АР и публичная витрина CM", guild=guild)
            async def market(interaction: discord.Interaction):
                await self.live(interaction, "market", shop_text, "/donate", shop_text(None))

            @add(name="справка", description="Игровые сервисы и полезные страницы", guild=guild)
            @app_commands.describe(раздел="Выберите раздел")
            @app_commands.choices(раздел=[app_commands.Choice(name=k, value=k) for k in GUIDE])
            async def guide(interaction: discord.Interaction, раздел: app_commands.Choice[str]):
                await reply(interaction, GUIDE.get(раздел.value, GUIDE["вход"]))
        else:
            for name, description in (("помощь", "Где открыть обращение в поддержку"),
                                      ("жалоба", "Где оставить приватную жалобу"),
                                      ("апелляция", "Где оспорить игровое решение")):
                add(name=name, description=description, guild=guild)(static(SUPPORT[name]))
            add(name="правила", description="Правила сервера и обработка данных", guild=guild)(
                static(f"Правила · {link('/rules')}\nОбработка данных · {link('/privacy')}"))
