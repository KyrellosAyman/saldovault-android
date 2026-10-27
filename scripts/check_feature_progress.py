"""Check the dashboard's embedded ticket register without browser dependencies."""
import json
import re
from collections import Counter
from datetime import datetime
from pathlib import Path


def check():
    root = Path(__file__).resolve().parents[1]
    html = (root / "features_progress.html").read_text(encoding="utf8")
    match = re.search(r'<script type="application/json" id="feature-data">(.*?)</script>', html, re.S)
    if not match:
        raise ValueError("Missing embedded feature register")
    data = json.loads(match[1])
    if data["schema"] != 1 or datetime.fromisoformat(data["updatedAt"]).tzinfo is None:
        raise ValueError("Invalid schema or timestamp")
    features = data["features"]
    tickets = [ticket for feature in features for ticket in feature["tickets"]]
    steps = [step for ticket in tickets for step in ticket.get("steps", [])]
    identities = [row["id"] for row in features + tickets + steps]
    if len(identities) != len(set(identities)):
        raise ValueError("Duplicate feature or ticket ID")
    statuses = {"verified", "active", "review", "queued", "blocked", "finding", "rejected"}
    ticket_ids = {ticket["id"] for ticket in tickets}
    current_ticket = data.get("currentTicket")
    active = [ticket["id"] for ticket in tickets if ticket["status"] == "active"]
    if active != ([current_ticket] if current_ticket else []):
        raise ValueError("Exactly the selected ticket may be active")
    if current_ticket is not None and not any(
            ticket["id"] == current_ticket and ticket["status"] == "active" for ticket in tickets):
        raise ValueError("Current ticket must name an active ticket")
    eligible = sorted([ticket for ticket in tickets if ticket["status"] not in {"verified", "rejected", "blocked"}],
                      key=lambda ticket: ticket["status"] != "active")
    if current_ticket != (eligible[0]["id"] if eligible else None):
        raise ValueError("Current ticket must lead the eligible execution order")
    verified_ids = {ticket["id"] for ticket in tickets if ticket["status"] == "verified"}
    if current_ticket and not set(next(ticket for ticket in tickets if ticket["id"] == current_ticket).get("depends", [])) <= verified_ids:
        raise ValueError("Current ticket has unverified prerequisites")
    paths = list(data["sources"])
    review = data["review"]
    for key in ("definitionOfDone", "designAcceptance", "simplifications"):
        if not review[key] or any(not isinstance(item, str) or not item.strip() for item in review[key]):
            raise ValueError(f"Missing shared review checks: {key}")
    if not review["summary"] or not review["releaseBoundary"]:
        raise ValueError("Missing review/release boundary")
    for feature in features:
        if not feature["tickets"] or not feature["name"] or not feature["summary"]:
            raise ValueError(f"Incomplete feature {feature['id']}")
        if feature.get("code"):
            paths.append(feature["code"])
        if not feature.get("simplify") or feature.get("designTicket") not in {t["id"] for t in feature["tickets"]}:
            raise ValueError(f"Missing feature design scope: {feature['id']}")
    for ticket in tickets:
        if ticket["status"] not in statuses or not ticket["title"] or not ticket["accept"]:
            raise ValueError(f"Incomplete ticket {ticket['id']}")
        if any(not isinstance(item, str) or not item.strip() for item in ticket["accept"]):
            raise ValueError(f"Empty acceptance criterion in {ticket['id']}")
        if ticket["status"] == "verified" and not (ticket.get("scope") and ticket.get("evidence")):
            raise ValueError(f"Verified ticket lacks scope/evidence: {ticket['id']}")
        if not set(ticket.get("depends", [])) <= ticket_ids or ticket["id"] in ticket.get("depends", []):
            raise ValueError(f"Invalid dependency in {ticket['id']}")
        paths.extend(ticket.get("evidence", []))
        if ticket["status"] not in {"verified", "rejected"} and not 2 <= len(ticket.get("steps", [])) <= 5:
            raise ValueError(f"Unfinished ticket needs 2–5 bounded steps: {ticket['id']}")
        for index, step in enumerate(ticket.get("steps", []), 1):
            if step["id"] != f"{ticket['id']}.{index}" or step["status"] not in statuses or not step["check"].strip():
                raise ValueError(f"Invalid execution step: {ticket['id']}")
            if step["status"] == "verified" and not step.get("evidence"):
                raise ValueError(f"Verified step lacks evidence: {step['id']}")
            if ticket["status"] == "verified" and step["status"] != "verified":
                raise ValueError(f"Verified parent has unfinished step: {step['id']}")
            paths.extend(step.get("evidence", []))
    for path in paths:
        target = (root / path).resolve()
        if not target.is_relative_to(root) or not target.is_file():
            raise ValueError(f"Invalid or missing reference: {path}")
    roadmap = data["roadmap"]
    lanes = [lane["id"] for lane in roadmap["lanes"]]
    if len(lanes) != len(set(lanes)) or not roadmap["stages"] or not roadmap["parallelRules"]:
        raise ValueError("Invalid roadmap lanes/stages/rules")
    owners = {t["id"]: f["id"] for f in features for t in f["tickets"]}
    graph = {}
    for feature in features:
        plan = feature["roadmap"]
        if plan["lane"] not in lanes or not plan["reason"] or not plan["parallel"]:
            raise ValueError(f"Invalid roadmap feature: {feature['id']}")
        if len(plan["requires"]) != len(set(plan["requires"])) or not set(plan["requires"]) <= ticket_ids:
            raise ValueError(f"Invalid roadmap prerequisite: {feature['id']}")
        graph[feature["id"]] = {owners[t] for t in plan["requires"]}
    visiting, visited = set(), set()
    def visit(node):
        if node in visiting:
            raise ValueError(f"Roadmap dependency cycle at {node}")
        if node in visited:
            return
        visiting.add(node)
        for parent in graph[node]:
            visit(parent)
        visiting.remove(node)
        visited.add(node)
    for node in graph:
        visit(node)
    print(json.dumps({"features": len(features), "tickets": len(tickets),
                      "statuses": dict(Counter(t["status"] for t in tickets)),
                      "references": len(set(paths)), "executionSteps": len(steps),
                      "roadmapLanes": len(lanes), "dependencyEdges": sum(map(len, graph.values()))}, indent=2))


if __name__ == "__main__":
    check()
