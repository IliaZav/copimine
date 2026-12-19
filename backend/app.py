from contextlib import asynccontextmanager
from html import escape
from pathlib import Path
import hmac
import json
import logging
import re
import secrets
import time
from urllib.parse import urlsplit

from fastapi import FastAPI, HTTPException, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import FileResponse, HTMLResponse, JSONResponse, PlainTextResponse, RedirectResponse, Response
from fastapi.staticfiles import StaticFiles

from .admin_live import router as admin_live_router
from .auth import create_user, router as auth_router
from .analytics import router as analytics_router
from .attachments import router as attachments_router
from .cms import router as cms_router
from .config import Settings
from .db import Database
from . import easter
from .security import ANON_COOKIE, COOKIE, anonymous_csrf, current_user, digest, fail, signed_anonymous, valid_anonymous
from .domain import build_state, router as domain_router
from .game import GameAdapter
from .history import router as history_router
from .mail import router as mail_router
from .mfa import router as mfa_router
from .maps import router as maps_router
from .mapart import router as mapart_router
from .narcotics import router as narcotics_router
from .ops import router as ops_router

LOGGER = logging.getLogger("copimine.site")

# The four inline scripts in frontend/index.html are pinned by hash. Editing any of them
# requires recomputing this list (scripts above stop loading otherwise, the page stays blank).
SITE_CSP = (
    "default-src 'self'; "
    "script-src 'self' 'sha256-pSVJdIq1jRIlzWQKa3g0UuRWuip3puoNmO5Lsdzj/uc=' "
    "'sha256-EX0O0xR2fST3O7nurZD8S5PXeFfjqlRZRWCxPYJOw0Y=' "
    "'sha256-EpW5/oov5qNltRC237doLObhBPcDR5U9KQVN0L4W34A=' "
    "'sha256-LfSLHVCdM6MXCr2IjLxWIplWWMa0spJY6IwMIADPBbk='; "
    "style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data:; connect-src 'self'; "
    "frame-src 'self'; media-src 'self'; worker-src 'self' blob:; manifest-src 'self'; object-src 'none'; "
    "base-uri 'self'; form-action 'self'; frame-ancestors 'none'"
)


def create_app(settings=None):
    settings = settings or Settings.from_env()
    database = Database(settings.database_url)

    @asynccontextmanager
    async def lifespan(app):
        database.initialize()
        if settings.bootstrap_owner and settings.bootstrap_password:
            with database.transaction() as db:
                exists = db.execute("SELECT id FROM cm_site_users WHERE role='owner'").fetchone()
            if not exists:
                create_user(database, settings.bootstrap_owner, settings.bootstrap_password, role="owner")
                database.audit({"id": "system", "name": "system"}, "owner.bootstrap", settings.bootstrap_owner)
        yield

    app = FastAPI(title="CopiMine", version="8.0.0", lifespan=lifespan, docs_url=None, redoc_url=None, openapi_url=None)
    app.state.settings, app.state.database = settings, database
    app.state.game = GameAdapter(settings, database)

    def json_error_path(request):
        return request.url.path.startswith(("/api/", "/maps/"))

    def error_page(status, incident=""):
        try:
            template = (settings.frontend / "error.html").read_text(encoding="utf-8")
        except OSError:
            return HTMLResponse("<!doctype html><meta charset='utf-8'><title>Ошибка</title><p>Ошибка " + str(status), status_code=status)
        return HTMLResponse(
            template.replace("{{CODE}}", str(status)).replace("{{INCIDENT}}", escape(incident, quote=True)),
            status_code=status, headers={"Cache-Control": "no-store"},
        )

    @app.exception_handler(HTTPException)
    async def http_error(request, error):
        detail = error.detail if isinstance(error.detail, dict) else {"code": "request_failed", "message": str(error.detail)}
        if not json_error_path(request):
            return error_page(error.status_code, detail.get("incident", ""))
        return JSONResponse({"error": detail, "message": detail.get("message", "Ошибка запроса")}, status_code=error.status_code)

    @app.exception_handler(RequestValidationError)
    async def validation_error(request, error):
        return JSONResponse({"error": {"code": "validation", "message": "Проверьте заполнение полей формы."}}, status_code=422)

    @app.exception_handler(Exception)
    async def unexpected_error(request, error):
        incident = secrets.token_hex(6)
        LOGGER.error("Request failed incident=%s path=%s type=%s", incident, request.url.path, type(error).__name__)
        if not json_error_path(request):
            return error_page(500, incident)
        return JSONResponse({"error": {"code": "internal_error", "message": "Не удалось выполнить запрос. Повторите позже.", "incident": incident}}, status_code=500)

    @app.middleware("http")
    async def request_context(request, call_next):
        request.state.user = request.state.session = None
        request.state.csrf = ""
        anonymous = request.cookies.get(ANON_COOKIE, "")
        fresh_anon = not valid_anonymous(anonymous, settings.secret_key)
        if fresh_anon:
            anonymous = signed_anonymous(settings.secret_key)
        request.state.anonymous = anonymous
        request.state.csrf = anonymous_csrf(anonymous, settings.secret_key)
        if request.url.path.startswith(("/api/", "/maps/")):
            token = request.cookies.get(COOKIE)
            if token:
                with database.transaction() as db:
                    row = db.execute("SELECT * FROM cm_site_sessions WHERE token_hash=%s AND revoked_s=0 AND expires_s>%s", (digest(token), int(time.time()))).fetchone()
                    if row:
                        user = db.execute("SELECT * FROM cm_site_users WHERE id=%s AND enabled=1", (row["user_id"],)).fetchone()
                        if user and (not user["blocked_until_s"] or user["blocked_until_s"] <= time.time()):
                            request.state.session, request.state.user = dict(row), dict(user)
                            request.state.csrf = row["csrf"]
            if request.method not in {"GET", "HEAD", "OPTIONS"}:
                origin = request.headers.get("origin", "").rstrip("/")
                if origin != settings.public_url.rstrip("/"):
                    return JSONResponse({"error": {"code": "origin", "message": "Запрос отправлен с другого адреса сайта."}}, status_code=403)
                csrf = request.headers.get("x-csrf-token", request.headers.get("x-review-csrf", ""))
                if not csrf or not hmac.compare_digest(csrf, request.state.csrf):
                    return JSONResponse({"error": {"code": "csrf", "message": "Сеанс изменился. Обновите страницу и повторите действие."}}, status_code=403)
                chunks, total = [], 0
                max_request_bytes = 6 * 1024 * 1024 if request.url.path in {"/api/v6/admin/content/gallery/image", "/api/v6/mapart/image"} else 128 * 1024
                if "/media" in request.url.path or request.url.path.endswith("/texture"):
                    max_request_bytes = 12 * 1024 * 1024
                async for chunk in request.stream():
                    total += len(chunk)
                    if total > max_request_bytes:
                        return JSONResponse({"error": {"code": "request_too_large", "message": "Запрос слишком большой."}}, status_code=413)
                    chunks.append(chunk)
                request._body = b"".join(chunks)
                try:
                    if not isinstance(json.loads(request._body or b"{}"), dict):
                        raise ValueError("Object required")
                except (ValueError, UnicodeError):
                    return JSONResponse({"error": {"code": "invalid_json", "message": "Ожидался JSON-объект с параметрами формы."}}, status_code=422)
        response = await call_next(request)
        if fresh_anon and request.url.path.startswith("/api/"):
            response.set_cookie(ANON_COOKIE, anonymous, httponly=True, secure=settings.secure_cookies, samesite="lax", max_age=86400, path="/")
        response.headers["X-Content-Type-Options"] = "nosniff"
        response.headers["Referrer-Policy"] = "strict-origin-when-cross-origin"
        if "X-Frame-Options" not in response.headers:
            response.headers["X-Frame-Options"] = "DENY"
        response.headers["Permissions-Policy"] = "camera=(), microphone=(), geolocation=()"
        response.headers.setdefault("Cross-Origin-Opener-Policy", "same-origin")
        if not request.url.path.startswith("/api/"):
            response.headers.setdefault("Content-Security-Policy", SITE_CSP)
        if request.url.path.startswith("/api/") and not request.url.path.startswith("/api/v6/gallery/"):
            response.headers["Cache-Control"] = "no-store"
        if settings.secure_cookies:
            response.headers["Strict-Transport-Security"] = "max-age=31536000"
        return response

    app.include_router(auth_router)
    app.include_router(admin_live_router)
    app.include_router(analytics_router)
    app.include_router(attachments_router)
    app.include_router(domain_router)
    app.include_router(cms_router)
    app.include_router(easter.router)
    app.include_router(history_router)
    app.include_router(mail_router)
    app.include_router(mfa_router)
    app.include_router(maps_router)
    app.include_router(mapart_router)
    app.include_router(narcotics_router)
    app.include_router(ops_router)
    
    @app.get("/api/health")
    def health():
        with database.transaction() as db:
            db.execute("SELECT 1").fetchone()
        return {"status": "ok", "version": "8.0.0", "storage": "sqlite-test" if database.sqlite else "postgresql", "production": True}

    @app.get("/api/v6/providers")
    def providers():
        return {"mail": {"configured": bool(settings.smtp_host), "ready": bool(settings.smtp_host and settings.mail_domain_ready)}, "payments": {"enabled": False}}

    @app.get("/api/v6/state")
    def state(request: Request):
        return build_state(request)

    @app.get("/api/v7/catalog")
    def private_catalog(request: Request):
        current_user(request, "catalog.manage")
        return {"items": app.state.game.catalog(private=True)}

    @app.get("/")
    @app.head("/")
    def index():
        return FileResponse(settings.frontend / "index.html", headers={"Cache-Control": "no-cache"})


    # The site uses hash routing, so "/" is the only indexable URL. Keeping the
    # sitemap honest beats listing thin shells that all render the same page.
    base = settings.public_url.rstrip("/")

    @app.get("/robots.txt")
    @app.head("/robots.txt")
    def robots():
        return PlainTextResponse(
            "User-agent: *\nAllow: /\nDisallow: /api/\nDisallow: /admin\nDisallow: /account\n"
            "Disallow: /auth\nDisallow: /settings\nDisallow: /cart\nSitemap: " + base + "/sitemap.xml\n"
        )

    @app.get("/sitemap.xml")
    @app.head("/sitemap.xml")
    def sitemap():
        return Response(
            '<?xml version="1.0" encoding="UTF-8"?>'
            '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">'
            '<url><loc>' + escape(base) + '/</loc><changefreq>daily</changefreq></url>'
            "</urlset>",
            media_type="application/xml",
        )

    @app.get("/manifest.webmanifest")
    @app.head("/manifest.webmanifest")
    def manifest():
        return FileResponse(settings.frontend / "manifest.webmanifest", media_type="application/manifest+json")

    # Пасхалки нет ни в одном меню: попасть можно только по прямому адресу.
    @app.get("/teapot")
    @app.head("/teapot")
    def teapot(request: Request):
        try:
            easter.guard(request)
        except HTTPException:
            pass
        else:
            easter.record(request)
        return error_page(418)

    # Stable launcher URLs point only at a separately verified, immutable client pack.
    # No fallback to the 26.3 client when a compatible pack has not been staged.
    def client_pack():
        root = settings.frontend / "assets" / "downloads"
        try:
            manifest = root / "copimine-fabric-manifest.json"
            if manifest.is_symlink():
                raise ValueError("unexpected symlink")
            data = json.loads(manifest.read_text(encoding="utf-8"))
            if (set(data) != {"schema", "minecraft", "loader", "javaMin", "mod", "archive"}
                    or data["schema"] != 1
                    or not re.fullmatch(r"[0-9.]+", data["minecraft"])
                    or type(data["javaMin"]) is not int or data["javaMin"] < 25
                    or set(data["loader"]) != {"id", "min", "verified"}
                    or data["loader"]["id"] != "fabric"
                    or any(not re.fullmatch(r"[0-9.]+", data["loader"][k]) for k in ("min", "verified"))
                    or any(set(data[k]) != {"file", "sha256", "bytes"} for k in ("mod", "archive"))):
                raise ValueError("invalid client pack manifest")
            file = data["archive"]["file"]
            digest = data["archive"]["sha256"]
            size = data["archive"]["bytes"]
            mod = data["mod"]
            if (not re.fullmatch(r"copimine-fabric-[0-9.]+-mc[0-9.]+-[0-9a-f]{12}\.zip", file)
                    or not re.fullmatch(r"CopiMine-[0-9.]+\+[0-9.]+\.jar", mod["file"])
                    or any(not re.fullmatch(r"[0-9a-f]{64}", d) for d in (digest, mod["sha256"]))
                    or any(type(n) is not int or n < 1 for n in (size, mod["bytes"]))
                    or not file.endswith("-" + mod["sha256"][:12] + ".zip")):
                raise ValueError("invalid client pack file")
            archive = root / file
            if archive.is_symlink() or not archive.is_file() or archive.stat().st_size != size:
                raise ValueError("client pack unavailable")
        except (OSError, ValueError, KeyError, TypeError):
            return None
        return data

    @app.api_route("/downloads/copimine-mods.zip", methods=["GET", "HEAD"])
    def client_download():
        data = client_pack()
        if data is None:
            return error_page(404)
        return RedirectResponse("/assets/downloads/" + data["archive"]["file"], status_code=307,
                                headers={"Cache-Control": "no-store"})

    @app.api_route("/downloads/copimine-mods.manifest.json", methods=["GET", "HEAD"])
    def client_download_manifest():
        data = client_pack()
        if data is None:
            return error_page(404)
        return JSONResponse(data, headers={"Cache-Control": "no-store"})

    app.mount("/assets", StaticFiles(directory=settings.frontend / "assets"), name="assets")
    # Only immutable release reference data is public. Administrative action
    # definitions and incidental files must never be exposed by a directory mount.
    public_data_files = frozenset({
        "catalog-current.json", "catalog-v6-public.json", "content-v6-public.json",
        "materials-base.json", "materials-v6.json", "materials.json",
        "map-manifest.json", "map-source.json",
    })

    @app.get("/data/{filename}")
    @app.head("/data/{filename}")
    def public_reference_data(filename: str):
        if filename not in public_data_files:
            fail(404, "not_found", "Файл не найден.")
        path = settings.frontend / "data" / filename
        if not path.is_file():
            fail(404, "not_found", "Файл не найден.")
        return FileResponse(path, media_type="application/json",
                            headers={"Cache-Control": "public, max-age=3600"})

    @app.get("/{filename}.html")
    def html_route(filename: str):
        if filename not in {"index", "account", "admin", "auth", "cart", "donate", "download", "error", "launcher-link", "map", "register", "rules", "settings", "shop"}:
            fail(404, "not_found", "Страница не найдена.")
        return FileResponse(settings.frontend / (filename + ".html"))

    # Роутер сайта живёт в hash (#/account), поэтому голый путь до него не доходит.
    # Такие адреса встречаются в переписке и автодополнении браузера — отдаём оболочку,
    # маршрут выберет клиент. Проверка последняя: статические и служебные пути уже обслужены.
    _SHELL_ALIASES = frozenset({
        "account", "admin", "shop", "donate", "auth", "cart", "orders",
        "settings", "map", "players", "inbox", "support",
    })

    @app.api_route("/{path:path}", methods=["GET", "HEAD"])
    def catch_all(path: str, request: Request):
        if path.startswith(("api/", "maps/")):
            return JSONResponse({"error": {"code": "not_found", "message": "Запрос не найден."}}, status_code=404)
        if path.lower() in _SHELL_ALIASES:
            return FileResponse(settings.frontend / "index.html", headers={"Cache-Control": "no-cache"})
        return error_page(404)

    return app
