"""Read-only plan coverage check; no build, network or acceptance changes."""
from pathlib import Path
from collections import Counter
import re

ROOT = Path(__file__).resolve().parent.parent / "docs/project"
ID = r"F-\d{3}"

def require(condition, message):
    if not condition:
        raise ValueError(message)

def feature_rows(name, columns):
    rows = {}
    for line in (ROOT / name).read_text(encoding="utf-8").splitlines():
        if not re.match(r"^\| "+ID+r" \| [MHO] \|", line):
            continue
        cells = [c.strip() for c in line.split("|")[1:-1]]
        require(len(cells)==columns, "Unexpected feature row columns: "+cells[0])
        require(cells[0] not in rows, "Duplicate feature: "+cells[0])
        rows[cells[0]]=cells[1:]
    return rows

def main():
    scope=feature_rows("feature-scope-v1.2.md",4)
    evidence=feature_rows("current-delivery-evidence.md",6)
    expected={f"F-{i:03}" for i in range(1,92)}
    require(set(scope)==set(evidence)==expected,"Canonical ID set mismatch")
    require(Counter(row[0] for row in scope.values())=={"M":45,"H":43,"O":3},"Priority accounting changed; review owner scope")
    require(all(scope[k][:2]==evidence[k][:2] for k in expected),"Feature title or priority mismatch")
    require({k for k,row in scope.items() if row[0]=="O"}=={"F-042","F-055","F-075"},"Optional scope changed")
    require({k for k,row in evidence.items() if row[2]=="OPT"}=={"F-042","F-055","F-075"},"Optional evidence class changed")
    require({k for k,row in evidence.items() if row[2]=="DEF"}=={"F-087"},"Deferred evidence class changed")
    packages={}
    owners={}
    for line in (ROOT/"execution-plan.md").read_text(encoding="utf-8").splitlines():
        if not re.match(r"^\| (?:WP-\d{2}|DEFERRED) \|",line):
            continue
        cells=[c.strip() for c in line.split("|")[1:-1]]
        require(len(cells)==4,"Invalid plan row")
        package,area,assigned,gate=cells
        require(package not in packages and bool(area) and bool(gate),"Duplicate or incomplete package: "+package)
        ids=[] if assigned=="—" else assigned.split(", ")
        require(all(re.fullmatch(ID,k) for k in ids),"Invalid primary ID in "+package)
        packages[package]=ids
        for k in ids:
            require(k not in owners,"Duplicate primary ownership: "+k)
            owners[k]=package
    require(list(packages)==[f"WP-{i:02}" for i in range(1,11)]+["DEFERRED"],"Work-package order changed")
    require(set(owners)==expected,"Missing or unknown primary feature IDs")
    require(packages["DEFERRED"]==["F-087"] and not packages["WP-10"],"Deferred or whole-product assignment mismatch")
    require(all(packages[f"WP-{i:02}"] for i in range(1,10)),"Empty active work package")
    print("PASS 91 canonical IDs, matching evidence titles/priorities, 91 unique owners, 10 work packages, 3 optional, F-087 deferred")
    print("Scope coverage only; no functional or release acceptance inferred.")

if __name__=="__main__":
    try:
        main()
    except (ValueError,OSError) as exc:
        raise SystemExit("BLOCKED: "+str(exc)) from None
