"""NexusAI Python plugin adapter SDK."""

from nexus_sdk.adapter import AskRequest, NexusAdapter, create_app, iter_with_heartbeat
from nexus_sdk.context import NexusContext, verify_plugin_key
from nexus_sdk.errors import ERROR_HTTP_STATUS, NexusApiError, NexusErrorCode
from nexus_sdk.events import (
    DonePayload,
    ErrorPayload,
    EventSequenceError,
    EventStream,
    MetaPayload,
    NexusEvent,
    NexusEventType,
    ProgressPayload,
    ProgressStep,
    StepTracker,
    SqlPayload,
    TablePayload,
    TextPayload,
    Usage,
    validate_event_sequence,
)
from nexus_sdk.manifest import PluginManifest, ManifestValidationError, load_manifest, validate_manifest_file
from nexus_sdk.sse import HEARTBEAT_COMMENT, SSEDecoder, SSEProtocolError, decode_event, decode_sse, encode_sse

__all__ = [
    "AskRequest",
    "DonePayload",
    "ERROR_HTTP_STATUS",
    "ErrorPayload",
    "EventSequenceError",
    "EventStream",
    "HEARTBEAT_COMMENT",
    "ManifestValidationError",
    "MetaPayload",
    "NexusAdapter",
    "NexusApiError",
    "NexusContext",
    "NexusErrorCode",
    "NexusEvent",
    "NexusEventType",
    "PluginManifest",
    "ProgressPayload",
    "ProgressStep",
    "SSEDecoder",
    "SSEProtocolError",
    "SqlPayload",
    "StepTracker",
    "TablePayload",
    "TextPayload",
    "Usage",
    "create_app",
    "decode_event",
    "decode_sse",
    "encode_sse",
    "iter_with_heartbeat",
    "load_manifest",
    "validate_event_sequence",
    "validate_manifest_file",
    "verify_plugin_key",
]