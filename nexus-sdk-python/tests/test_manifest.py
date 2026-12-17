from __future__ import annotations

import copy
from pathlib import Path

import pytest
import yaml

from nexus_sdk.manifest import (
    ManifestValidationError,
    load_manifest,
    validate_manifest_dict,
)

REPO_ROOT = Path(__file__).resolve().parents[2]
PLUGIN_MANIFESTS = [
    REPO_ROOT / "plugins" / "askdata-adapter" / "nexus-plugin.yaml",
    REPO_ROOT / "plugins" / "askkb-adapter" / "nexus-plugin.yaml",
    REPO_ROOT / "plugins" / "mock-adapter" / "nexus-plugin.yaml",
]


def _base_manifest() -> dict:
    return {
        "id": "ask-data",
        "name": "智慧问数",
        "version": "1.0.0",
        "type": "capability",
        "category": "query-data",
        "runtime": {
            "mode": "remote",
            "baseUrl": "http://nexus-askdata-adapter:8101",
            "healthPath": "/health",
        },
        "capabilities": ["nl2sql"],
        "api": {"ask": {"method": "POST", "path": "/ask", "streaming": "sse"}},
        "frontend": {
            "render": "portal-native",
            "menu": [{"title": "智慧问数", "path": "/apps/ask-data", "permission": "askdata:chat"}],
        },
        "permissions": [{"code": "askdata:chat", "name": "使用智慧问数"}],
    }


@pytest.mark.parametrize("manifest_path", PLUGIN_MANIFESTS)
def test_repo_manifests_are_valid(manifest_path: Path) -> None:
    manifest = load_manifest(manifest_path)
    assert manifest.id in {"ask-data", "ask-kb", "mock-adapter"}
    assert manifest.version == "1.0.0"
    assert manifest.permission_codes


def test_ask_data_manifest_matches_contract() -> None:
    manifest = load_manifest(PLUGIN_MANIFESTS[0])
    assert manifest.id == "ask-data"
    assert manifest.runtime.baseUrl == "http://nexus-askdata-adapter:8101"
    assert manifest.backend == {"baseUrl": "http://data-agent:8000"}
    assert manifest.capabilities == ["nl2sql", "nl2metric", "sql-view", "table-result"]
    assert manifest.permission_codes == ["askdata:chat", "askdata:dataset:manage"]


def test_ask_kb_manifest_matches_contract() -> None:
    manifest = load_manifest(PLUGIN_MANIFESTS[1])
    assert manifest.id == "ask-kb"
    assert manifest.backend == {
        "import": "http://shopkeeper-import:8000",
        "query": "http://shopkeeper-query:8001",
    }
    assert manifest.api["ask"]["submitThenStream"] is True
    assert len(manifest.api["extra"]) == 3
    assert [item.path for item in manifest.frontend.menu] == ["/apps/ask-kb", "/apps/ask-kb/import"]


@pytest.mark.parametrize(
    ("field", "expected_fragment"),
    [
        ("id", "id"),
        ("name", "name"),
        ("version", "version"),
        ("type", "type"),
        ("category", "category"),
        ("runtime", "runtime"),
        ("capabilities", "capabilities"),
        ("api", "api"),
        ("frontend", "frontend"),
        ("permissions", "permissions"),
    ],
)
def test_missing_required_field_is_rejected(field: str, expected_fragment: str) -> None:
    manifest = _base_manifest()
    del manifest[field]
    with pytest.raises(ManifestValidationError) as exc_info:
        validate_manifest_dict(manifest)
    assert expected_fragment in str(exc_info.value)


def test_missing_runtime_base_url_is_rejected() -> None:
    manifest = _base_manifest()
    del manifest["runtime"]["baseUrl"]
    with pytest.raises(ManifestValidationError, match="runtime.baseUrl"):
        validate_manifest_dict(manifest)


def test_invalid_enum_and_patterns_are_rejected() -> None:
    cases = [
        (("id",), "Bad_ID"),
        (("version",), "1.0"),
        (("type",), "unknown"),
        (("category",), "chat"),
        (("runtime", "mode"), "cloud"),
        (("runtime", "baseUrl"), "ftp://example.com"),
        (("frontend", "render"), "react"),
        (("permissions",), [{"code": "BadCode"}]),
        (("permissions",), ["askdata_chat"]),
    ]
    for path, bad_value in cases:
        manifest = copy.deepcopy(_base_manifest())
        target = manifest
        for key in path[:-1]:
            target = target[key]
        target[path[-1]] = bad_value
        with pytest.raises(ManifestValidationError, match=path[-1]):
            validate_manifest_dict(manifest)


def test_permissions_shorthand_codes_are_supported() -> None:
    manifest = _base_manifest()
    manifest["permissions"] = ["askdata:chat", "askdata:dataset:manage"]
    validate_manifest_dict(manifest)
    typed = load_manifest_data(manifest)
    assert typed.permission_codes == ["askdata:chat", "askdata:dataset:manage"]


def load_manifest_data(data: dict):
    from nexus_sdk.manifest import PluginManifest

    validate_manifest_dict(data)
    return PluginManifest.model_validate(data)


def test_unknown_top_level_field_is_rejected() -> None:
    manifest = _base_manifest()
    manifest["unexpected"] = True
    with pytest.raises(ManifestValidationError, match="unexpected"):
        validate_manifest_dict(manifest)


def test_yaml_roundtrip_matches_schema_file() -> None:
    raw = yaml.safe_load(PLUGIN_MANIFESTS[0].read_text(encoding="utf-8"))
    assert raw["id"] == "ask-data"
    assert "runtime" in raw and "baseUrl" in raw["runtime"]