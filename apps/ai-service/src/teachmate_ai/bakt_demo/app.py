"""HTTP API of the defence demo. Binds to 127.0.0.1 only; the bundle comes from TEACHMATE_BAKT_BUNDLE.

POST /internal/v1/bakt-demo:predict
  {"history": [{"topicId": 2, "level": "medium", "correct": true, "elapsedMinutes": 1, "confidence": null}],
   "next": {"topicId": 2, "level": "hard"}}
POST /internal/v1/bakt-demo/practice:next
  {"responses": [{"itemId": "t1-e1", "choice": 1, "seconds": 42, "confidence": null}], "maxItems": 19}
GET  /internal/v1/bakt-demo/health
"""

import os
from collections.abc import Callable
from contextlib import asynccontextmanager
from typing import Literal, Self

from fastapi import FastAPI, Request
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse
from pydantic import BaseModel, ConfigDict, Field, StrictBool, model_validator

from .practice import ItemBank, Response, next_step
from .predictor import Answer, DemoPredictor

MAX_HISTORY = 500
CORS_ENV = "TEACHMATE_BAKT_CORS_ORIGINS"
DEFAULT_ORIGINS = "http://localhost:5173,http://127.0.0.1:5173,http://localhost:5174,http://127.0.0.1:5174"


class Item(BaseModel):
    model_config = ConfigDict(extra="forbid")

    topicId: int = Field(ge=1)
    b: float | None = None
    level: Literal["easy", "medium", "hard"] | None = None

    @model_validator(mode="after")
    def check_difficulty(self) -> Self:
        if (self.b is None) == (self.level is None):
            raise ValueError("Cần đúng một trong hai: b hoặc level.")
        return self


class AnsweredItem(Item):
    correct: StrictBool
    elapsedMinutes: float | None = Field(default=None, ge=0)
    confidence: float | None = Field(default=None, ge=0, le=1)


class PredictRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    history: list[AnsweredItem] = Field(max_length=MAX_HISTORY)
    next: Item | None = None


class PracticeResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    itemId: str = Field(min_length=1)
    choice: int = Field(ge=0)
    seconds: float | None = Field(default=None, ge=0)
    confidence: float | None = Field(default=None, ge=0, le=1)


class PracticeRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    responses: list[PracticeResponse] = Field(max_length=MAX_HISTORY)
    maxItems: int = Field(default=19, ge=1, le=MAX_HISTORY)


class TopicMastery(BaseModel):
    topicId: int
    topic: str
    theta: float
    thetaSd: float
    masteryPct: float
    nAnswered: int
    weakProb: float | None = None


class PredictResponse(BaseModel):
    pNext: float | None
    pNextSource: str | None
    pNextBakt: float | None
    pNextIrt: float | None
    mastery: list[TopicMastery]
    trajectory: list[list[float]]
    model: dict


def _mastery(rows: list[dict]) -> list[TopicMastery]:
    return [
        TopicMastery(
            topicId=m["topic_id"],
            topic=m["topic"],
            theta=m["theta"],
            thetaSd=m["theta_sd"],
            masteryPct=m["mastery_pct"],
            nAnswered=m["n_answered"],
            weakProb=m.get("weak_prob"),
        )
        for m in rows
    ]


def create_app(
    loader: Callable[[], DemoPredictor | None] = DemoPredictor.from_env,
    bank_loader: Callable[[], ItemBank] = ItemBank.from_env,
) -> FastAPI:
    @asynccontextmanager
    async def lifespan(application: FastAPI):
        application.state.predictor = loader()
        application.state.bank = bank_loader()
        yield

    application = FastAPI(lifespan=lifespan, docs_url=None, redoc_url=None, openapi_url=None)
    origins = [o for o in os.environ.get(CORS_ENV, DEFAULT_ORIGINS).split(",") if o]
    application.add_middleware(
        CORSMiddleware, allow_origins=origins, allow_methods=["GET", "POST"], allow_headers=["Content-Type"]
    )

    def model_info(predictor: DemoPredictor) -> dict:
        b = predictor.bundle
        return {
            "name": b["name"],
            "use": b["use"],
            "source": b["source"],
            "members": len(b["members"]),
            "nextModel": f"stack {predictor.stacking['candidate']}" if predictor.stacking else "bakt",
            "masteryModel": f"irt1pl-hier (rho={predictor.rho})",
            "levelB": predictor.level_b,
        }

    @application.get("/internal/v1/bakt-demo/health")
    def health(request: Request):
        predictor: DemoPredictor | None = request.app.state.predictor
        if predictor is None:
            return JSONResponse(status_code=503, content={"code": "MODEL_UNAVAILABLE"})
        bank: ItemBank = request.app.state.bank
        return {
            "status": "ok",
            "model": model_info(predictor),
            "bank": {"version": bank.version, "items": len(bank.items), "difficultySource": bank.b_source},
        }

    @application.post("/internal/v1/bakt-demo:predict", response_model=PredictResponse)
    def predict(payload: PredictRequest, request: Request):
        predictor: DemoPredictor | None = request.app.state.predictor
        if predictor is None:
            return JSONResponse(status_code=503, content={"code": "MODEL_UNAVAILABLE"})
        try:
            history = [
                Answer(
                    h.topicId,
                    predictor.difficulty(h.b, h.level),
                    int(h.correct),
                    h.elapsedMinutes,
                    h.confidence,
                )
                for h in payload.history
            ]
            nxt = payload.next
            out = predictor.predict(
                history, nxt.topicId if nxt else None, predictor.difficulty(nxt.b, nxt.level) if nxt else None
            )
        except ValueError as error:
            return JSONResponse(status_code=422, content={"code": "INVALID_INPUT", "message": str(error)})
        return PredictResponse(
            pNext=out["p_next"],
            pNextSource=out["p_next_source"],
            pNextBakt=out["p_next_bakt"],
            pNextIrt=out["p_next_irt"],
            trajectory=out["trajectory"],
            model=model_info(predictor),
            mastery=_mastery(out["mastery"]),
        )

    @application.post("/internal/v1/bakt-demo/practice:next")
    def practice_next(payload: PracticeRequest, request: Request):
        predictor: DemoPredictor | None = request.app.state.predictor
        if predictor is None:
            return JSONResponse(status_code=503, content={"code": "MODEL_UNAVAILABLE"})
        bank: ItemBank = request.app.state.bank
        responses = [Response(r.itemId, r.choice, r.seconds, r.confidence) for r in payload.responses]
        try:
            out = next_step(predictor, bank, responses, payload.maxItems)
        except ValueError as error:
            return JSONResponse(status_code=422, content={"code": "INVALID_INPUT", "message": str(error)})
        return {
            "nextItem": out["next_item"],
            "done": out["done"],
            "graded": out["graded"],
            "pNext": out["p_next"],
            "pNextSource": out["p_next_source"],
            "pNextBakt": out["p_next_bakt"],
            "pNextIrt": out["p_next_irt"],
            "mastery": [m.model_dump() for m in _mastery(out["mastery"])],
            "trajectory": out["trajectory"],
            "selection": out["selection"],
            "tau": out["tau"],
            "bankVersion": bank.version,
            "difficultySource": out["difficulty_source"],
            "model": model_info(predictor),
        }

    return application


def main() -> None:
    import uvicorn

    if not os.environ.get("TEACHMATE_BAKT_BUNDLE"):
        raise SystemExit("Đặt TEACHMATE_BAKT_BUNDLE trỏ tới thư mục bundle (xuất từ teachmate-research).")
    uvicorn.run(create_app(), host="127.0.0.1", port=int(os.environ.get("TEACHMATE_BAKT_PORT", "8765")))
