import argparse
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

_SCRIPTS_DIR = str(Path(__file__).resolve().parent)
if _SCRIPTS_DIR not in sys.path:
    sys.path.insert(0, _SCRIPTS_DIR)

from zehn_tools.config import PROJECT_ROOT, STATUS_FILE
from zehn_tools.git import current_branch, current_commit, git_status
from zehn_tools.markdown import write_markdown
from zehn_tools.system import operating_system, python_version


def run_pytest_summary() -> str:
    result = subprocess.run(
        [sys.executable, "-B", "-m", "pytest", "tests", "-p", "no:cacheprovider", "-q"],
        cwd=PROJECT_ROOT,
        capture_output=True,
        text=True,
        check=False,
    )
    lines = [line.strip() for line in result.stdout.splitlines() if line.strip()]
    summary = lines[-1] if lines else f"pytest exited with code {result.returncode}"
    return f"{summary} (exit code {result.returncode})"


def collect_status(*, run_tests: bool = False) -> dict:
    return {
        "updated": datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M:%S UTC"),
        "branch": current_branch(PROJECT_ROOT),
        "commit": current_commit(PROJECT_ROOT),
        "git_status": git_status(PROJECT_ROOT),
        "python": python_version(),
        "os": operating_system(),
        "tests": run_pytest_summary() if run_tests else "Run `python scripts/update_status.py --run-tests` to collect.",
    }


def render_status(data: dict) -> str:
    git_state = data["git_status"] if data["git_status"] else "Clean working tree"
    return f"""# Project Status

> AUTO GENERATED FILE

Do not edit manually.

---

# Last Updated

{data["updated"]}

---

# Repository

## Branch

{data["branch"]}

## Commit

{data["commit"]}

## Working Tree

{git_state}

---

# Environment

## Python

{data["python"]}

## Operating System

{data["os"]}

---

# Current Milestone

Thesis Completion — Evaluation, Projections & Demo Polish (Post-T3)

---

# Current Objective

Finalize multi-model LLM evaluation, read-only Reality projections, thesis demonstration UI, and synchronized RFC documentation.

---

# Tests

{data["tests"]}

---

# Next Task

See:

docs/07_NEXT_TASK.md
"""


def main():
    parser = argparse.ArgumentParser(description="Regenerate docs/03_STATUS.md")
    parser.add_argument("--run-tests", action="store_true", help="Execute pytest and record the summary")
    args = parser.parse_args()

    status = collect_status(run_tests=args.run_tests)
    write_markdown(STATUS_FILE, render_status(status))
    print("Project status updated successfully.")


if __name__ == "__main__":
    main()
