## Disposable website acceptance

Requirements: Python 3.12 with the application dependencies + httpx, PostgreSQL 17 test binaries/data share and the original game migrations (001/002/018/019/020). The runner initializes its own temporary PostgreSQL and starts Uvicorn, a loopback-only SMTP sink, and an explicitly synthetic typed bridge. No existing DSN or production credential is used.

```sh
export CPM_QA_PG_HOME=/tmp/copimine-qa-resume/pg/usr
export CPM_QA_GAME_MIGRATIONS=/path/to/copimine/db/migrations
export CPM_QA_PY_DEPS=/tmp/copimine-qa-resume/py
export PYTHONPATH="$PWD/.deps:$CPM_QA_PY_DEPS:$PWD"
python3 tests/native_web_smoke.py
```

See the final SHA marker for the exact combined web/SQL/templates source used. This is not a production game/mail smoke, and intentionally does not auto-send a real email. To avoid a false positive, the marker is never produced if the checkout changes during the run.
