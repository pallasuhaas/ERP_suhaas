#!/usr/bin/env python3
"""
Demo data for the SchoolHub admin + management portals (Vidyaverse).

Creates, through the normal REST APIs (so every validation rule applies):
  - 60 students (grades 1-10, sections A/B) with a guardian each (phone = parent-portal login)
  - fee structures for academic year 2026-27 (tuition per term, books, lab, transport, food)
  - discount policies (sibling / merit / staff child / need-based) applied to some tuition invoices
  - invoices for every student, and payments with a realistic mix of early, on-time, late,
    partial and overdue behaviour, up to "today"
  - 3 vehicles + 3 routes with stops, ~36 students assigned to transport
  - a dozen support tickets in different states

Everything created is recorded in demo_manifest.json next to this script, so it can be removed cleanly:

    python seed_demo_data.py            # create
    python seed_demo_data.py --remove   # delete everything this script created

Service URLs default to the local dev ports; override with --student/--payment/--transport/--notification.
Run it once: it refuses to seed again while a manifest exists (use --remove first).
"""
import argparse, json, os, random, sys, urllib.error, urllib.request
from datetime import date, timedelta

HERE = os.path.dirname(os.path.abspath(__file__))
MANIFEST = os.path.join(HERE, "demo_manifest.json")
AY = "2026-27"
TERMS = [date(2026, 4, 15), date(2026, 7, 15), date(2026, 10, 15), date(2027, 1, 15)]
FIRST = ["Aarav", "Vivaan", "Aditya", "Vihaan", "Arjun", "Sai", "Reyansh", "Krishna", "Ishaan", "Shaurya",
         "Ananya", "Diya", "Aadhya", "Saanvi", "Myra", "Anika", "Navya", "Ira", "Kiara", "Meera",
         "Rohan", "Kabir", "Dev", "Yash", "Aryan", "Riya", "Tara", "Nisha", "Pooja", "Sneha"]
LAST = ["Sharma", "Verma", "Reddy", "Nair", "Iyer", "Patel", "Gupta", "Rao", "Menon", "Kulkarni",
        "Joshi", "Singh", "Das", "Pillai", "Bhat", "Chopra", "Mehta", "Naidu", "Shetty", "Kapoor"]
PARENT_FIRST_M = ["Rajesh", "Suresh", "Anil", "Vikram", "Manoj", "Prakash", "Sanjay", "Ravi", "Kiran", "Deepak"]
PARENT_FIRST_F = ["Lakshmi", "Priya", "Kavitha", "Sunita", "Anjali", "Deepa", "Rekha", "Swati", "Meena", "Geeta"]
TICKET_CATS = ["Fee Payment", "Transport / Bus", "Account Access", "School Communication", "Other"]


class Api:
    def __init__(self, urls):
        self.u = urls

    def call(self, method, svc, path, body=None):
        data = json.dumps(body).encode() if body is not None else None
        req = urllib.request.Request(self.u[svc] + path, data=data, method=method,
                                     headers={"Content-Type": "application/json"})
        try:
            with urllib.request.urlopen(req, timeout=30) as r:
                raw = r.read().decode()
                return r.status, (json.loads(raw) if raw else None)
        except urllib.error.HTTPError as e:
            return e.code, e.read().decode()[:300]

    def ok(self, method, svc, path, body=None):
        s, b = self.call(method, svc, path, body)
        if s >= 300:
            sys.exit(f"\n{method} {svc}{path} failed: {s} {b}")
        return b


def seed(api, n_students, today):
    rnd = random.Random(2026)
    M = {k: [] for k in ["students", "fee_structures", "discounts", "invoices", "transactions",
                         "vehicles", "routes", "assignments", "tickets"]}
    def save():
        json.dump(M, open(MANIFEST, "w"), indent=1)

    # ── students + guardians ──
    print("students ", end="", flush=True)
    students = []
    for k in range(n_students):
        grade = k % 10 + 1
        first, last = rnd.choice(FIRST), rnd.choice(LAST)
        birth = date(2026 - (grade + 5), rnd.randint(1, 12), rnd.randint(1, 28))
        admitted_this_year = k % 12 == 0
        admitted = (date(2026, rnd.randint(4, 6), rnd.randint(1, 28)) if admitted_this_year
                    else date(rnd.randint(max(2018, birth.year + 4), 2025), rnd.choice([4, 5, 6]), rnd.randint(1, 28)))
        s = api.ok("POST", "student", "/api/students", {
            "firstName": first, "lastName": last, "dateOfBirth": birth.isoformat(),
            "gender": "Male" if first in FIRST[:10] + FIRST[20:25] else "Female",
            "admissionNumber": f"DEMO{AY[2:4]}{k + 1:03d}", "admissionDate": admitted.isoformat(),
            "gradeLevel": str(grade), "section": "A" if k % 20 < 10 else "B"})
        M["students"].append(s["studentId"])
        mother = k % 3 != 0
        api.ok("POST", "student", f"/api/guardians/student/{s['studentId']}", {
            "fullName": f"{rnd.choice(PARENT_FIRST_F if mother else PARENT_FIRST_M)} {last}",
            "relationship": "Mother" if mother else "Father", "phone": f"70420{k + 1:05d}"})
        students.append({**s, "grade": grade})
        print(".", end="", flush=True)
    save()

    # ── fee structures ──
    print("\nfee structures ", end="", flush=True)
    fs = {}
    def structure(key, grade, fee_type, amount, due):
        b = api.ok("POST", "payment", "/api/fee-structures", {"academicYear": AY, "gradeLevel": grade, "feeType": fee_type,
                                                           "amount": amount, "dueDate": due.isoformat(), "recurring": fee_type in ("TUITION", "TRANSPORT", "FOOD")})
        M["fee_structures"].append(b["feeStructureId"]); fs[key] = b
    for g in range(1, 11):
        term_fee = 12000 if g <= 5 else 15000 if g <= 8 else 18000
        for t, due in enumerate(TERMS):
            structure(("TUITION", g, t), str(g), "TUITION", term_fee, due)
        structure(("BOOKS", g), str(g), "BOOKS", 3000 + 200 * g, date(2026, 5, 10))
        if g >= 6:
            structure(("LAB", g), str(g), "LAB", 2500, date(2026, 8, 1))
    for t, due in enumerate(TERMS):
        structure(("TRANSPORT", t), "ALL", "TRANSPORT", 4500, due)
        structure(("FOOD", t), "ALL", "FOOD", 6000, due)
    print(len(fs)); save()

    # ── discount policies ──
    pol = {}
    for crit, name, pct in [("SIBLING", "Sibling discount", 10), ("MERIT", "Merit scholarship", 25),
                            ("STAFF_CHILD", "Staff child concession", 50), ("OTHER", "Need-based support", 15)]:
        b = api.ok("POST", "payment", "/api/discount-policies", {"name": f"{name} {AY}", "criteria": crit, "discountPercentage": pct,
                                                              "validFrom": "2026-04-01", "validTo": "2027-03-31"})
        M["discounts"].append(b["discountId"]); pol[crit] = b
    save()

    # ── who gets what ──
    ids = [s["studentId"] for s in students]
    shuffled = ids[:]; rnd.shuffle(shuffled)
    discount_of = {}
    for sid in shuffled[:8]: discount_of[sid] = "SIBLING"
    for sid in shuffled[8:12]: discount_of[sid] = "MERIT"
    for sid in shuffled[12:14]: discount_of[sid] = "STAFF_CHILD"
    for sid in shuffled[14:17]: discount_of[sid] = "OTHER"
    transport_kids = set(shuffled[5:41])            # 36 on the bus
    food_kids = set(shuffled[30:45])                # 15 on the meal plan
    profile = {}                                    # payment behaviour
    for sid in ids:
        x = rnd.random()
        profile[sid] = "early" if x < 0.40 else "ontime" if x < 0.75 else "late" if x < 0.92 else "defaulter"

    modes = ["UPI"] * 9 + ["CARD"] * 4 + ["BANK_TRANSFER"] * 4 + ["CASH"] * 3

    def pay(inv, sid):
        """Decide whether/when this invoice was paid, record the payments, set the invoice status."""
        due = date.fromisoformat(inv["dueDate"]); total = inv["totalAmount"]; p = profile[sid]
        if p == "early":     when = due - timedelta(days=rnd.randint(7, 20))
        elif p == "ontime":  when = due - timedelta(days=rnd.randint(0, 6))
        elif p == "late":    when = due + timedelta(days=rnd.randint(4, 45))
        else:                when = due + timedelta(days=rnd.randint(20, 80)) if rnd.random() < 0.35 else None
        if when is None or when > today:
            if p == "defaulter" and due < today and rnd.random() < 0.6:      # a failed attempt
                t = api.ok("POST", "payment", f"/api/payment-transactions?invoiceId={inv['invoiceId']}", {
                    "paymentDate": min(today, due + timedelta(days=3)).isoformat(), "paymentMode": "CARD",
                    "amountPaid": total, "referenceNumber": f"DEMO-FAIL-{inv['invoiceId']}", "status": "FAILURE"})
                M["transactions"].append(t["transactionId"])
            return
        partial = p in ("late", "defaulter") and rnd.random() < 0.25
        amount = round(total * 0.5, 2) if partial else total
        t = api.ok("POST", "payment", f"/api/payment-transactions?invoiceId={inv['invoiceId']}", {
            "paymentDate": when.isoformat(), "paymentMode": rnd.choice(modes), "amountPaid": amount,
            "referenceNumber": f"DEMO-{inv['invoiceId']}", "status": "SUCCESS"})
        M["transactions"].append(t["transactionId"])
        api.ok("PUT", "payment", f"/api/fee-invoices/{inv['invoiceId']}", {
            "invoiceDate": inv["invoiceDate"], "dueDate": inv["dueDate"], "totalAmount": total,
            "discountApplied": inv["discountApplied"], "status": "PARTIAL" if partial else "PAID"})

    # ── invoices + payments ──
    print("invoices + payments ", end="", flush=True)
    for s in students:
        sid, g = s["studentId"], s["grade"]
        lines = [(fs[("TUITION", g, t)], discount_of.get(sid)) for t in range(4)] + [(fs[("BOOKS", g)], None)]
        if g >= 6: lines.append((fs[("LAB", g)], None))
        if sid in transport_kids: lines += [(fs[("TRANSPORT", t)], None) for t in range(4)]
        if sid in food_kids: lines += [(fs[("FOOD", t)], None) for t in range(4)]
        for structure_, crit in lines:
            due = date.fromisoformat(structure_["dueDate"])
            q = f"studentId={sid}&feeStructureId={structure_['feeStructureId']}" + (f"&discountId={pol[crit]['discountId']}" if crit else "")
            inv = api.ok("POST", "payment", f"/api/fee-invoices?{q}", {
                "invoiceDate": (due - timedelta(days=20)).isoformat(), "dueDate": due.isoformat(), "status": "UNPAID"})
            M["invoices"].append(inv["invoiceId"])
            if due - timedelta(days=20) <= today:
                pay(inv, sid)
        print(".", end="", flush=True)
    save()

    # ── transport ──
    print("\ntransport ", end="", flush=True)
    routes = []
    for reg, vtype, cap, rname, start, end, stops in [
        ("DEMO-KA01-4521", "BUS", 40, "Demo Route A - North", "Hebbal", "School Main Gate", ["Hebbal", "RT Nagar", "Mekhri Circle", "Sadashivanagar"]),
        ("DEMO-KA01-7834", "BUS", 32, "Demo Route B - East", "Whitefield", "School Main Gate", ["Whitefield", "Marathahalli", "HAL", "Indiranagar"]),
        ("DEMO-KA05-1190", "VAN", 14, "Demo Route C - South", "Jayanagar", "School Side Gate", ["Jayanagar 4th Block", "JP Nagar", "BTM Layout"])]:
        v = api.ok("POST", "transport", "/api/vehicles", {"registrationNumber": reg, "vehicleType": vtype, "capacity": cap, "status": "ACTIVE"})
        M["vehicles"].append(v["vehicleId"])
        r = api.ok("POST", "transport", f"/api/transport-routes?vehicleId={v['vehicleId']}",
                   {"routeName": rname, "startPoint": start, "endPoint": end, "distanceKm": rnd.randint(8, 22), "estimatedTimeMinutes": rnd.randint(35, 70)})
        M["routes"].append(r["routeId"])
        for i, stop in enumerate(stops, 1):
            api.ok("POST", "transport", f"/api/route-stops/route/{r['routeId']}", {"stopName": stop, "sequenceOrder": i})
        routes.append((r, v, stops))
    for k, sid in enumerate(sorted(transport_kids)):
        r, v, stops = routes[0] if k < 20 else routes[1] if k < 30 else routes[2]
        a = api.ok("POST", "transport", f"/api/transport-assignments?studentId={sid}&routeId={r['routeId']}&vehicleId={v['vehicleId']}",
                   {"pickupPoint": rnd.choice(stops), "dropPoint": r["endPoint"], "effectiveFrom": "2026-06-01"})
        M["assignments"].append(a["assignmentId"])
    save()

    # ── tickets ──
    print("tickets", flush=True)
    for k in range(12):
        sid = shuffled[k * 3]
        cat = TICKET_CATS[k % len(TICKET_CATS)]
        t = api.ok("POST", "notification", f"/api/tickets/student/{sid}", {
            "parentName": "Demo Parent", "category": cat, "subject": f"{cat} query",
            "description": "Demo ticket created by seed_demo_data.py"})
        M["tickets"].append(t["ticketId"])
        state = ["OPEN", "OPEN", "IN_PROGRESS", "RESOLVED", "RESOLVED", "CLOSED"][k % 6]
        if state != "OPEN":
            api.ok("POST", "notification", f"/api/tickets/{t['ticketId']}/replies",
                   {"senderType": "ADMIN", "senderName": "School Admin", "content": "We are looking into this."})
        if state in ("RESOLVED", "CLOSED"):
            api.ok("PATCH", "notification", f"/api/tickets/{t['ticketId']}/status?status={state}")
    save()
    return M


def remove(api):
    if not os.path.exists(MANIFEST):
        sys.exit("No demo_manifest.json - nothing to remove.")
    M = json.load(open(MANIFEST))
    order = [("transactions", "payment", "/api/payment-transactions/"), ("invoices", "payment", "/api/fee-invoices/"),
             ("discounts", "payment", "/api/discount-policies/"), ("fee_structures", "payment", "/api/fee-structures/"),
             ("assignments", "transport", "/api/transport-assignments/"), ("routes", "transport", "/api/transport-routes/"),
             ("vehicles", "transport", "/api/vehicles/"), ("tickets", "notification", "/api/tickets/")]
    failed = {}
    for key, svc, path in order:
        bad = [i for i in M.get(key, []) if api.call("DELETE", svc, f"{path}{i}")[0] not in (200, 204, 404)]
        print(f"{key:15} {len(M.get(key, [])) - len(bad):4} removed" + (f", {len(bad)} failed" if bad else ""))
        if bad: failed[key] = bad
    bad = []
    for sid in M.get("students", []):          # students are soft-deleted: first DELETE archives, second removes
        s1, _ = api.call("DELETE", "student", f"/api/students/{sid}")
        s2, b = api.call("DELETE", "student", f"/api/students/{sid}") if s1 == 200 else (s1, None)
        if s2 not in (200, 404): bad.append(sid)
    print(f"{'students':15} {len(M.get('students', [])) - len(bad):4} removed" + (f", {len(bad)} kept (still referenced)" if bad else ""))
    if bad: failed["students"] = bad
    if failed:
        json.dump(failed, open(MANIFEST, "w"), indent=1)
        sys.exit("Some records could not be removed; demo_manifest.json now lists only those.")
    os.remove(MANIFEST)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--remove", action="store_true", help="delete everything listed in demo_manifest.json")
    ap.add_argument("--students", type=int, default=60)
    ap.add_argument("--today", default=date.today().isoformat(), help="treat this date as today (payments never go past it)")
    ap.add_argument("--student", default="http://localhost:8091")
    ap.add_argument("--payment", default="http://localhost:8092")
    ap.add_argument("--transport", default="http://localhost:8093")
    ap.add_argument("--notification", default="http://localhost:8094")
    a = ap.parse_args()
    api = Api({"student": a.student, "payment": a.payment, "transport": a.transport, "notification": a.notification})
    if a.remove:
        return remove(api)
    if os.path.exists(MANIFEST):
        sys.exit("demo_manifest.json exists - demo data is already seeded. Run with --remove first.")
    M = seed(api, a.students, date.fromisoformat(a.today))
    print("created: " + ", ".join(f"{len(v)} {k}" for k, v in M.items()))
    print(f"manifest: {MANIFEST}")


if __name__ == "__main__":
    main()
