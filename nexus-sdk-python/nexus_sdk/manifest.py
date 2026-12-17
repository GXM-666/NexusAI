"""Plugin manifest loading and JSON Schema validation."""

from __future__ import annotations

import json
import os
import re
from pathlib import Path
from typing import Any

import yaml
from jsonschema import Draft202012Validator, FormatChecker
from pydantic import BaseModel, ConfigDict, Field


class ManifestValidationError(ValueError):
    """Raised when a nexus-plugin.yaml violates the manifest contract."""

    def __init__(self, errors: list[str]) -> None:
        self.errors = errors
        super().__init__("Manifest validation failed:\n" + "\n".join(f"  - {item}" for item in errors))


def default_schema_path() -> Path:
    override = os.environ.get("NEXUS_PLUGIN_SCHEMA")
    if override:
        return Path(override)
    return Path(__file__).resolve().parents[2] / "docs" / "schema" / "nexus-plugin.schema.json"


def load_schema(schema_path: str | Path | None = None) -> dict[str, Any]:
    path = Path(schema_path) if schema_path is not None else default_schema_path()
    if not path.is_file():
        raise FileNotFoundError(f"Manifest JSON Schema not found: {path}")
    with path.open("r", encoding="utf-8") as schema_file:
        if path.suffix in {".yaml", ".yml"}:
            return yaml.safe_load(schema_file)
        return json.load(schema_file)


def validate_manifest_dict(data: Any, schema_path: str | Path | None = None) -> None:
    """Validate a manifest mapping against JSON Schema; raise ManifestValidationError on failure."""
    if not isinstance(data, dict):
        raise ManifestValidationError(["manifest root must be a mapping/object"])

    validator = Draft202012Validator(load_schema(schema_path), format_checker=FormatChecker())
    raw_errors = sorted(validator.iter_errors(data), key=lambda err: list(err.absolute_path))
    if not raw_errors:
        return

    messages: list[str] = []
    for err in raw_errors:
        location = ".".join(str(part) for part in err.absolute_path) or "<root>"
        if err.validator == "required":
            match = re.search(r"'([^']+)' is a required property", err.message)
            if match:
                location = f"{location}.{match.group(1)}" if location != "<root>" else match.group(1)
                messages.append(f"{location}: is a required property")
                continue
        messages.append(f"{location}: {err.message}")
    raise ManifestValidationError(messages)


class ManifestRuntime(BaseModel):
    model_config = ConfigDict(extra="forbid")

    mode: str
    baseUrl: str
    healthPath: str = "/health"


class ManifestAsk(BaseModel):
    model_config = ConfigDict(extra="forbid")

    method: str = "POST"
    path: str = "/ask"
    streaming: str = "sse"
    submitThenStream: bool = False


class ManifestMenu(BaseModel):
    model_config = ConfigDict(extra="forbid")

    title: str
    path: str
    icon: str | None = None
    permission: str | None = None
    iframeUrl: str | None = None


class ManifestFrontend(BaseModel):
    model_config = ConfigDict(extra="forbid")

    render: str
    mountPath: str | None = None
    entry: str | None = None
    iframeUrl: str | None = None
    menu: list[ManifestMenu] = Field(default_factory=list)


class PluginManifest(BaseModel):
    """Typed view of a validated manifest. Unknown keys are kept out of the typed view."""

    model_config = ConfigDict(extra="ignore")

    id: str
    name: str
    description: str | None = None
    version: str
    type: str
    category: str
    runtime: ManifestRuntime
    backend: dict[str, str] | None = None
    capabilities: list[str]
    api: dict[str, Any]
    frontend: ManifestFrontend
    permissions: list[str | dict[str, str]]
    requires: dict[str, Any] | None = None
    configSchema: list[dict[str, Any]] | None = None

    @property
    def permission_codes(self) -> list[str]:
        codes: list[str] = []
        for item in self.permissions:
            if isinstance(item, str):
                codes.append(item)
            elif isinstance(item, dict) and item.get("code"):
                codes.append(item["code"])
        return codes


def validate_manifest_file(path: str | Path, schema_path: str | Path | None = None) -> dict[str, Any]:
    manifest_path = Path(path)
    if not manifest_path.is_file():
        raise FileNotFoundError(f"Manifest file not found: {manifest_path}")
    with manifest_path.open("r", encoding="utf-8") as manifest_file:
        data = yaml.safe_load(manifest_file)
    validate_manifest_dict(data, schema_path)
    return data


def load_manifest(path: str | Path, schema_path: str | Path | None = None) -> PluginManifest:
    data = validate_manifest_file(path, schema_path)
    return PluginManifest.model_validate(data)