"""Server timer — no public API or secrets in logs."""
from .config import Settings
from .db import Database
from .game_identity import expire_pending

if __name__ == "__main__":
    settings=Settings.from_env()
    count=expire_pending(Database(settings.database_url))
    if count:print(f"Expired game reservations: {count}")
