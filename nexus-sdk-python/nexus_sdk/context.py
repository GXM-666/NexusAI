"""Gateway context headers (X-Nexus-*) parsing and plugin key verification."""

from __future__ import annotations

import hmac
import os
import uuid
from collections.abc import Mapping
from dataclasses import dataclass, field

from nexus_sdk.errors import NexusApiError, NexusErrorCode

HEADER_TENANT_ID = "X-Nexus-Tenant-Id"
HEADER_USER_ID = "X-Nexus-User-Id"
HEADER_USER_NAME = "X-Nexus-User-Name"
HEADER_TRACE_ID = "X-Nexus-Trace-Id"
HEADER_SESSION_ID = "X-Nexus-Session-Id"
HEADER_PLUGIN_KEY = "X-Nexus-Plugin-Key"
HEADER_DATA_SCOPE = "X-Nexus-Data-Scope"

REQUIRED_CONTEXT_HEADERS = (HEADER_TENANT_ID, HEADER_USER_ID, HEADER_TRACE_ID, HEADER_SESSION_ID)


def _header(headers: Mapping[str, str], name: str) -> str | None:
    if name in headers:
        return headers[name]
    lowered = name.lower()
    for key, value in headers.items():
        if key.lower() == lowered:
            return value
    return None


@dataclass(frozen=True)
class NexusContext:
    """Trusted gateway-injected request context."""

    tenant_id: str
    user_id: str
    trace_id: str
    session_id: str
    user_name: str | None = None
    data_scope: str | None = None
    message_id: str = field(default_factory=lambda: uuid.uuid4().hex)

    @classmethod
    def from_headers(cls, headers: Mapping[str, str], message_id: str | None = None) -> "NexusContext":
        values: dict[str, str] = {}
        missing: list[str] = []
        for name in REQUIRED_CONTEXT_HEADERS:
            value = _header(headers, name)
            if value is None or not value.strip():
                missing.append(name)
            else:
                values[name] = value.strip()
        if missing:
            raise NexusApiError(
                NexusErrorCode.INVALID_ARGUMENT,
                f"missing required gateway headers: {', '.join(missing)}",
            )
        return cls(
            tenant_id=values[HEADER_TENANT_ID],
            user_id=values[HEADER_USER_ID],
            trace_id=values[HEADER_TRACE_ID],
            session_id=values[HEADER_SESSION_ID],
            user_name=_header(headers, HEADER_USER_NAME),
            data_scope=_header(headers, HEADER_DATA_SCOPE),
            message_id=message_id or uuid.uuid4().hex,
        )

    def mapped_session_id(self) -> str:
        """Session namespace for downstream plugins: ``tenantId:userId:platformSessionId``."""
        return f"{self.tenant_id}:{self.user_id}:{self.session_id}"


def verify_plugin_key(headers: Mapping[str, str], expected_key: str | None) -> None:
    """Constant-time check of X-Nexus-Plugin-Key. Fail closed when no key is configured."""
    if not expected_key:
        raise NexusApiError(
            NexusErrorCode.UNAUTHORIZED,
            "adapter plugin key is not configured",
        )
    provided_key = _header(headers, HEADER_PLUGIN_KEY)
    if not provided_key:
        raise NexusApiError(NexusErrorCode.UNAUTHORIZED, f"missing {HEADER_PLUGIN_KEY} header")
    if not hmac.compare_digest(provided_key.encode("utf-8"), expected_key.encode("utf-8")):
        raise NexusApiError(NexusErrorCode.UNAUTHORIZED, "invalid plugin key")


def load_plugin_key(env_name: str = "NEXUS_PLUGIN_KEY", override: str | None = None) -> str | None:
    if override is not None:
        return override
    value = os.environ.get(env_name)
    return value.strip() if value and value.strip() else None