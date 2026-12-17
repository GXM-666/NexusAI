"""Validate one or more nexus-plugin.yaml files against docs/schema/nexus-plugin.schema.json."""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from nexus_sdk.manifest import ManifestValidationError, validate_manifest_file  # noqa: E402


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Validate NexusAI plugin manifests")
    parser.add_argument("manifests", nargs="+", help="Paths to nexus-plugin.yaml files")
    parser.add_argument("--schema", default=None, help="Override manifest JSON Schema path")
    args = parser.parse_args(argv)

    exit_code = 0
    for manifest_path in args.manifests:
        try:
            validate_manifest_file(manifest_path, args.schema)
            print(f"OK   {manifest_path}")
        except (ManifestValidationError, FileNotFoundError, ValueError) as exc:
            exit_code = 1
            print(f"FAIL {manifest_path}\n{exc}")
    return exit_code


if __name__ == "__main__":
    raise SystemExit(main())