#!/usr/bin/env python3
"""Run the production health watch. See prodhealth/__init__.py and docs/production-health.md."""

import pathlib
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
sys.dont_write_bytecode = True

from prodhealth.cli import main  # noqa: E402

if __name__ == "__main__":
    sys.exit(main())
