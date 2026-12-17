"""Unified NexusAI error codes and HTTP status mapping (contract §6)."""

from __future__ import annotations

from enum import Enum


class NexusErrorCode(str, Enum):
    UNAUTHORIZED = "UNAUTHORIZED"
    FORBIDDEN = "FORBIDDEN"
    PLUGIN_NOT_FOUND = "PLUGIN_NOT_FOUND"
    PLUGIN_UNAVAILABLE = "PLUGIN_UNAVAILABLE"
    PLUGIN_TIMEOUT = "PLUGIN_TIMEOUT"
    PLUGIN_ERROR = "PLUGIN_ERROR"
    INVALID_ARGUMENT = "INVALID_ARGUMENT"
    MODEL_ERROR = "MODEL_ERROR"
    RATE_LIMITED = "RATE_LIMITED"
    INTERNAL_ERROR = "INTERNAL_ERROR"


ERROR_HTTP_STATUS: dict[NexusErrorCode, int] = {
    NexusErrorCode.UNAUTHORIZED: 401,
    NexusErrorCode.FORBIDDEN: 403,
    NexusErrorCode.PLUGIN_NOT_FOUND: 404,
    NexusErrorCode.PLUGIN_UNAVAILABLE: 503,
    NexusErrorCode.PLUGIN_TIMEOUT: 504,
    NexusErrorCode.PLUGIN_ERROR: 502,
    NexusErrorCode.INVALID_ARGUMENT: 400,
    NexusErrorCode.MODEL_ERROR: 502,
    NexusErrorCode.RATE_LIMITED: 429,
    NexusErrorCode.INTERNAL_ERROR: 500,
}


class NexusApiError(Exception):
    """Non-streaming adapter error mapped to unified error JSON and HTTP status."""

    def __init__(
        self,
        code: NexusErrorCode | str,
        message: str,
        detail: str | None = None,
        http_status: int | None = None,
    ) -> None:
        self.code = NexusErrorCode(code) if not isinstance(code, NexusErrorCode) else code
        self.message = message
        self.detail = detail
        self.http_status = http_status if http_status is not None else ERROR_HTTP_STATUS[self.code]
        super().__init__(f"{self.code.value}: {message}")

    def to_body(self) -> dict[str, str]:
        body = {"code": self.code.value, "message": self.message}
        if self.detail:
            body["detail"] = self.detail
        return body