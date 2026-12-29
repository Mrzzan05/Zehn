from pathlib import Path
import sys

# Support both `python scripts/build_context.py` and `python -m scripts.build_context`.
_SCRIPTS_DIR = str(Path(__file__).resolve().parent)
if _SCRIPTS_DIR not in sys.path:
    sys.path.insert(0, _SCRIPTS_DIR)

from zehn_tools.config import (
    DOCS_DIR,
    CONTEXT_DIR,
)
from zehn_tools.context import (
    read_file,
    build_document,
)

GENERATED_DIR = CONTEXT_DIR / "generated"
RFC_DIR = DOCS_DIR / "rfc"

CONTEXTS = {
    "full_context.md": [
        ("Project Identity", DOCS_DIR / "00_PROJECT.md"),
        ("Architecture", DOCS_DIR / "01_ARCHITECTURE.md"),
        ("Decisions", DOCS_DIR / "02_DECISIONS.md"),
        ("Glossary", DOCS_DIR / "05_GLOSSARY.md"),
        ("AI Context", DOCS_DIR / "06_AI_CONTEXT.md"),
    ],
    "architecture_context.md": [
        ("Architecture", DOCS_DIR / "01_ARCHITECTURE.md"),
        ("Decisions", DOCS_DIR / "02_DECISIONS.md"),
        ("Glossary", DOCS_DIR / "05_GLOSSARY.md"),
        ("RFC-001 Reality Model", RFC_DIR / "RFC-001-reality-model.md"),
        ("RFC-002 Semantic Firewall", RFC_DIR / "RFC-002-semantic-firewall.md"),
        ("RFC-004 Assertion Engine", RFC_DIR / "RFC-004-assertion-engine.md"),
    ],
    "extraction_context.md": [
        ("Architecture", DOCS_DIR / "01_ARCHITECTURE.md"),
        ("Glossary", DOCS_DIR / "05_GLOSSARY.md"),
        ("RFC-003 Extraction Pipeline", RFC_DIR / "RFC-003-extraction-pipeline.md"),
        ("RFC-004 Assertion Engine", RFC_DIR / "RFC-004-assertion-engine.md"),
    ],
    "task_context.md": [
        ("Next Task", DOCS_DIR / "07_NEXT_TASK.md"),
        ("Status", DOCS_DIR / "03_STATUS.md"),
        ("Architecture", DOCS_DIR / "01_ARCHITECTURE.md"),
    ],
}


def build_context(filename, sources):
    sections = []
    for title, path in sources:
        content = read_file(path)
        if content:
            sections.append((title, content))

    output = build_document(sections)
    target = GENERATED_DIR / filename
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(output, encoding="utf-8")
    print(f"Generated: {target}")


def main():
    for filename, sources in CONTEXTS.items():
        build_context(filename, sources)


if __name__ == "__main__":
    main()
