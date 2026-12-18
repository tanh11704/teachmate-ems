FROM python:3.12-slim

COPY --from=ghcr.io/astral-sh/uv:0.10.12 /uv /usr/local/bin/uv
WORKDIR /app
ENV UV_LINK_MODE=copy UV_PYTHON_DOWNLOADS=never PYTHONUNBUFFERED=1 \
    OMP_NUM_THREADS=1 MKL_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1

COPY pyproject.toml uv.lock ./
RUN --mount=type=cache,target=/root/.cache/uv uv sync --locked --no-dev --no-install-project
COPY src ./src
RUN --mount=type=cache,target=/root/.cache/uv uv sync --locked --no-dev
COPY configs/bakt-demo ./configs/bakt-demo
COPY models/bakt-noid-eedi-demo-v1 ./models/bakt-noid-eedi-demo-v1

USER 10001:10001
CMD ["/app/.venv/bin/uvicorn", "teachmate_ai.bakt_demo.app:create_app", "--factory", "--host", "0.0.0.0", "--port", "8765", "--workers", "1", "--limit-concurrency", "8"]
