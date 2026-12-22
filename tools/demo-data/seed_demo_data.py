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
  - transport operations since June: school-day trips (route B often late), pickup/drop records for the last
    15 school days, weekly fuel fills + servicing/repairs/insurance, 14 incidents, live GPS pings
  - a dozen support tickets in different states
  - enrollment: 18 more students admitted across this year, 14 re-dated into last year's intake, 11 leavers
    (3 last year, 8 this year) with reasons, and a capacity for every demo class (a few full, one over, some under-filled)
  - exceptions: drivers for 2 of the 3 vehicles, invoices for this year's new admissions (3 left un-invoiced), 2 students
    without a parent phone, a bus rider who left but is still assigned, a recent failed card payment
  - staff: 17 teachers and 6 non-teaching staff (4 joined this year, 2 left this year, 1 left last year)
  - documents: five institution documents, one per category (3 PDFs, an XLSX fee sheet, a DOCX handbook)
  - enquiries: 16 for next year at every step (some lost with reasons) + 5 admitted ones linked to this year's new students

Everything created is recorded in demo_manifest.json next to this script, so it can be removed cleanly:

    python seed_demo_data.py            # create
    python seed_demo_data.py --remove   # delete everything this script created
    python seed_demo_data.py --add-transport-ops   # add the transport operations to an older demo seed
    python seed_demo_data.py --add-enrollment-data # add admissions/leavers/class capacities to an older demo seed
    python seed_demo_data.py --add-exceptions-data # add drivers, missing invoices and a few realistic exceptions
    python seed_demo_data.py --add-staff-data      # add demo teachers and non-teaching staff
    python seed_demo_data.py --add-documents-data  # upload five demo institution documents
    python seed_demo_data.py --add-inquiries-data  # add demo admission enquiries

Service URLs default to the local dev ports; override with --student/--payment/--transport/--notification.
Run it once: it refuses to seed again while a manifest exists (use --remove first).
"""
import argparse, json, os, random, sys, urllib.error, urllib.request
from datetime import date, datetime, timedelta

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
# seats per demo vehicle: A (20 riders) healthy, B (10 riders) full but often late, C (6 riders) under-filled
DEMO_CAPACITY = {"DEMO-KA01-4521": 24, "DEMO-KA01-7834": 12, "DEMO-KA05-1190": 14}
# per route letter: share of trips that run late, extra litres per fill, typical GPS spot (lat, lng) and live status
ROUTE_OPS = {"A": {"late": 0.06, "litres": (55, 70), "pos": (13.0358, 77.5970), "live": "EN_ROUTE"},
             "B": {"late": 0.38, "litres": (48, 62), "pos": (12.9569, 77.7011), "live": "DELAYED"},
             "C": {"late": 0.04, "litres": (28, 38), "pos": (12.9063, 77.5857), "live": "ARRIVED"}}
HOLIDAYS = {date(2026, 8, 15), date(2026, 10, 2)} | {date(2026, 10, 19) + timedelta(days=i) for i in range(5)}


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
        ("DEMO-KA01-4521", "BUS", DEMO_CAPACITY["DEMO-KA01-4521"], "Demo Route A - North", "Hebbal", "School Main Gate", ["Hebbal", "RT Nagar", "Mekhri Circle", "Sadashivanagar"]),
        ("DEMO-KA01-7834", "VAN", DEMO_CAPACITY["DEMO-KA01-7834"], "Demo Route B - East", "Whitefield", "School Main Gate", ["Whitefield", "Marathahalli", "HAL", "Indiranagar"]),
        ("DEMO-KA05-1190", "VAN", DEMO_CAPACITY["DEMO-KA05-1190"], "Demo Route C - South", "Jayanagar", "School Side Gate", ["Jayanagar 4th Block", "JP Nagar", "BTM Layout"])]:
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
    seed_transport_ops(api, M, today, save)
    seed_enrollment(api, M, today, save)
    seed_exceptions(api, M, today, save)
    seed_staff(api, M, today, save)
    seed_documents(api, M, today, save)
    seed_inquiries(api, M, today, save)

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


def seed_transport_ops(api, M, today, save):
    """Trips (on time / late), pickup records, fuel & running costs, incidents and live GPS pings for the demo routes."""
    rnd = random.Random(7)
    now = datetime.now().replace(microsecond=0)
    iso = lambda d: d.isoformat(timespec="seconds")
    for k in ("trips", "trip_statuses", "expenses", "incidents", "pings"):
        M.setdefault(k, [])

    routes = [api.ok("GET", "transport", f"/api/transport-routes/{rid}") for rid in M["routes"]]
    assignments = api.ok("GET", "transport", "/api/transport-assignments")
    ops = []
    for r in routes:
        letter = r["routeName"].split("Demo Route ")[1][0]
        v = r["vehicle"]
        if DEMO_CAPACITY.get(v["registrationNumber"]) not in (None, v["capacity"]):     # older seeds used 40/32-seat buses
            v = api.ok("PUT", "transport", f"/api/vehicles/{v['vehicleId']}", {
                "registrationNumber": v["registrationNumber"], "capacity": DEMO_CAPACITY[v["registrationNumber"]],
                "vehicleType": "BUS" if letter == "A" else "VAN", "status": v["status"]})
        riders = [a["studentId"] for a in assignments if (a.get("route") or {}).get("routeId") == r["routeId"]]
        ops.append((letter, r, v, riders))

    # ── trips + pickup records ──
    days = [today - timedelta(days=i) for i in range((today - date(2026, 6, 1)).days + 1)]
    days = sorted(d for d in days if d.weekday() < 5 and d not in HOLIDAYS)
    recent = set(days[-15:])
    print(f"trips ({len(days)} school days) ", end="", flush=True)
    for d in days:
        for letter, r, v, riders in ops:
            est = r.get("estimatedTimeMinutes") or 45
            for trip_type, hh, mm in (("PICKUP", 7, 0), ("DROPOFF", 15, 30)):
                start = datetime(d.year, d.month, d.day, hh, mm) + timedelta(minutes=rnd.randint(0, 6))
                late = rnd.random() < ROUTE_OPS[letter]["late"]
                end = start + timedelta(minutes=max(10, est + (rnd.randint(11, 35) if late else rnd.randint(-8, 8))))
                if end <= now:
                    body = {"tripDate": d.isoformat(), "tripType": trip_type, "status": "COMPLETED", "startTime": iso(start), "endTime": iso(end)}
                elif start <= now:
                    body = {"tripDate": d.isoformat(), "tripType": trip_type, "status": "IN_PROGRESS", "startTime": iso(start)}
                else:
                    body = {"tripDate": d.isoformat(), "tripType": trip_type, "status": "SCHEDULED"}
                t = api.ok("POST", "transport", f"/api/trip-sessions?vehicleId={v['vehicleId']}&routeId={r['routeId']}", body)
                M["trips"].append(t["tripId"])
                if d in recent and body["status"] != "SCHEDULED":
                    for sid in riders:
                        missed = rnd.random() < (0.07 if letter == "B" else 0.02)
                        st = {"pickupStatus": "MISSED" if missed else "PICKED_UP",
                              "dropoffStatus": "MISSED" if missed else ("DROPPED_OFF" if body["status"] == "COMPLETED" else "PENDING")}
                        if not missed:
                            st["pickupTime"] = iso(start + timedelta(minutes=rnd.randint(2, max(3, est // 2))))
                            if body["status"] == "COMPLETED":
                                st["dropoffTime"] = iso(end)
                        s = api.ok("POST", "transport", f"/api/student-trip-status?studentId={sid}&tripId={t['tripId']}", st)
                        M["trip_statuses"].append(s["statusId"])
        if d.day == 1 or d == days[-1]:
            print(".", end="", flush=True)
    save()

    # ── running costs ──
    print("\nexpenses ", end="", flush=True)
    def expense(v, d, category, amount, **extra):
        if d > today:
            return
        e = api.ok("POST", "transport", f"/api/vehicle-expenses?vehicleId={v['vehicleId']}",
                   {"expenseDate": d.isoformat(), "category": category, "amount": round(amount, 2), **extra})
        M["expenses"].append(e["expenseId"])
    for letter, r, v, riders in ops:
        odo = {"A": 18400, "B": 31250, "C": 9100}[letter]
        lo, hi = ROUTE_OPS[letter]["litres"]
        for d in days:
            if d.weekday() == 0:                                   # weekly fill on Mondays
                litres = rnd.uniform(lo, hi); odo += rnd.randint(150, 230) if letter != "C" else rnd.randint(90, 140)
                expense(v, d, "FUEL", litres * rnd.uniform(94.5, 96.8), litres=round(litres, 1), odometerKm=odo,
                        vendor={"A": "Indian Oil, Hebbal", "B": "HP, Marathahalli", "C": "Bharat Petroleum, JP Nagar"}[letter])
        expense(v, date(2026, 6, 5), "INSURANCE", {"A": 32000, "B": 21000, "C": 18000}[letter], vendor="New India Assurance", notes="Annual policy")
        for d in (date(2026, 7, 13), date(2026, 10, 12)):
            expense(v, d, "MAINTENANCE", rnd.uniform(6000, 9000), vendor="Authorised service centre", notes="Periodic service")
    by = {o[0]: o for o in ops}
    expense(by["A"][2], date(2026, 8, 22), "TYRES", 28400, vendor="MRF Tyres", notes="2 rear tyres")
    expense(by["B"][2], date(2026, 9, 16), "REPAIR", 18750, vendor="Sri Sai Motors", notes="Clutch plate after breakdown")
    expense(by["B"][2], date(2026, 11, 18), "REPAIR", 3900, vendor="Roadside assistance", notes="Puncture + tow")
    expense(by["A"][2], date(2026, 11, 9), "REPAIR", 4600, vendor="Sri Sai Motors", notes="Door sensor")
    expense(by["C"][2], date(2026, 11, 20), "REPAIR", 3200, vendor="Auto Electricals", notes="AC blower")
    save()

    # ── incidents ──
    print("incidents ", end="", flush=True)
    for when, letter, kind, sev, text, resolve_after_h in [
        ("2026-06-18T08:10", "B", "DELAY", "LOW", "Traffic jam at Marathahalli bridge, 25 min late", 1),
        ("2026-07-07T07:40", "B", "DELAY", "MEDIUM", "Waterlogging on Outer Ring Road", 3),
        ("2026-07-22T15:50", "A", "STUDENT_BEHAVIOUR", "LOW", "Two students arguing on the bus", 20),
        ("2026-08-12T07:55", "A", "ACCIDENT", "MEDIUM", "Minor scrape with an auto at RT Nagar, no injuries", 26),
        ("2026-08-28T16:05", "C", "MEDICAL", "MEDIUM", "Student felt unwell; parent informed and picked up", 2),
        ("2026-09-16T07:30", "B", "BREAKDOWN", "HIGH", "Clutch failure near HAL; replacement van sent", 3),
        ("2026-09-29T08:05", "B", "DELAY", "LOW", "Road works at Indiranagar", 1),
        ("2026-10-14T15:45", "A", "OTHER", "LOW", "Driver reported faulty door sensor", 48),
        ("2026-11-04T07:50", "B", "DELAY", "MEDIUM", "Route diversion due to metro work", 6),
        ("2026-11-11T16:00", "C", "STUDENT_BEHAVIOUR", "LOW", "Seat belt not worn; student counselled", 24),
        ("2026-11-18T07:35", "B", "BREAKDOWN", "HIGH", "Flat tyre on Whitefield main road", 4),
        ("2026-11-25T08:00", "A", "DELAY", "LOW", "Late start, driver unwell; spare driver sent", None),
        ("2026-11-28T15:40", "B", "ACCIDENT", "MEDIUM", "Side mirror broken by a passing truck", None),
        ("2026-12-01T07:45", "B", "DELAY", "LOW", "Heavy traffic at Marathahalli", None)]:
        at = datetime.fromisoformat(when)
        if at > now:
            continue
        _, r, v, _ = by[letter]
        i = api.ok("POST", "transport", f"/api/incidents?vehicleId={v['vehicleId']}&routeId={r['routeId']}",
                   {"occurredAt": iso(at), "type": kind, "severity": sev, "description": text, "reportedBy": "Driver"})
        M["incidents"].append(i["incidentId"])
        if resolve_after_h is not None and at + timedelta(hours=resolve_after_h) <= now:
            api.ok("PATCH", "transport", f"/api/incidents/{i['incidentId']}/resolve",
                   {"notes": "Handled by transport desk", "resolvedAt": iso(at + timedelta(hours=resolve_after_h))})
    save()

    # ── live GPS: a few pings per bus in the last 20 minutes ──
    print("gps", flush=True)
    for letter, r, v, riders in ops:
        lat, lng = ROUTE_OPS[letter]["pos"]
        for k, mins in enumerate((18, 12, 6, 2)):
            status = ROUTE_OPS[letter]["live"] if k == 3 else "EN_ROUTE"
            p = api.ok("POST", "transport", f"/api/vehicle-tracking?vehicleId={v['vehicleId']}", {
                "timestamp": iso(now - timedelta(minutes=mins)), "latitude": round(lat + 0.004 * k, 6),
                "longitude": round(lng - 0.003 * k, 6), "tripType": "PICKUP" if now.hour < 12 else "DROPOFF", "status": status})
            M["pings"].append(p["trackingId"])
    save()


def seed_enrollment(api, M, today, save):
    """Admissions spread over this year and last, students who left (with reasons) and class capacities."""
    rnd = random.Random(11)
    M.setdefault("class_capacities", [])
    existing = [api.ok("GET", "student", f"/api/students/{sid}") for sid in M["students"]]
    riders = {a["studentId"] for a in api.ok("GET", "transport", "/api/transport-assignments")}

    def put(s, **changes):
        body = {k: s[k] for k in ("firstName", "lastName", "dateOfBirth", "gender", "admissionNumber",
                                  "admissionDate", "gradeLevel", "section", "status")}
        return api.ok("PUT", "student", f"/api/students/{s['studentId']}", {**body, **changes})

    # ── last year's intake: re-date 14 older students into 2025-26 (spread over the year, most in Apr-Jun) ──
    print("enrollment: admissions ", end="", flush=True)
    last_year_dates = [date(2025, 4, 7), date(2025, 4, 21), date(2025, 5, 5), date(2025, 5, 19), date(2025, 6, 2),
                       date(2025, 6, 10), date(2025, 6, 23), date(2025, 7, 14), date(2025, 8, 11), date(2025, 9, 8),
                       date(2025, 11, 17), date(2025, 12, 1), date(2026, 1, 12), date(2026, 2, 9)]
    older = [s for s in existing if s["admissionDate"] < "2026-04-01"]
    redated = set()
    for s, d in zip(older[1::3], last_year_dates):
        put(s, admissionDate=d.isoformat())
        redated.add(s["studentId"])
        print(".", end="", flush=True)

    # ── this year's intake: 18 new students across the months so far ──
    new_dates = [date(2026, 4, 2), date(2026, 4, 6), date(2026, 4, 13), date(2026, 4, 27), date(2026, 5, 4),
                 date(2026, 5, 18), date(2026, 5, 25), date(2026, 6, 1), date(2026, 6, 8), date(2026, 6, 15),
                 date(2026, 7, 6), date(2026, 7, 20), date(2026, 8, 17), date(2026, 9, 14), date(2026, 10, 5),
                 date(2026, 11, 2), date(2026, 11, 23), date(2026, 12, 7)]
    n0 = len(M["students"])
    for j, d in enumerate(x for x in new_dates if x <= today):
        grade = [1, 1, 2, 3, 1, 4, 6, 1, 2, 5, 3, 7, 1, 8, 2, 4, 6, 1][j]
        first, last = rnd.choice(FIRST), rnd.choice(LAST)
        s = api.ok("POST", "student", "/api/students", {
            "firstName": first, "lastName": last,
            "dateOfBirth": date(2026 - (grade + 5), rnd.randint(1, 12), rnd.randint(1, 28)).isoformat(),
            "gender": "Male" if first in FIRST[:10] + FIRST[20:25] else "Female",
            "admissionNumber": f"DEMO{AY[2:4]}{n0 + j + 1:03d}", "admissionDate": d.isoformat(),
            "gradeLevel": str(grade), "section": "A" if j % 3 else "B", "status": "ACTIVE"})
        M["students"].append(s["studentId"])
        api.ok("POST", "student", f"/api/guardians/student/{s['studentId']}", {
            "fullName": f"{rnd.choice(PARENT_FIRST_F)} {last}", "relationship": "Mother", "phone": f"70420{n0 + j + 1:05d}"})
        print(".", end="", flush=True)
    save()

    # ── leavers: 3 last year, 8 this year (students who don't ride the bus, admitted well before) ──
    print("\nenrollment: leavers ", end="", flush=True)
    pool = [s for s in existing if s["studentId"] not in riders and s["studentId"] not in redated
            and s["admissionDate"] < "2025-01-01"]
    rnd.shuffle(pool)
    leavers = [(date(2025, 6, 20), "TRANSFERRED"), (date(2025, 11, 14), "RELOCATED"), (date(2026, 2, 27), "FEE_ISSUES"),
               (date(2026, 5, 29), "TRANSFERRED"), (date(2026, 6, 26), "RELOCATED"), (date(2026, 7, 31), "TRANSFERRED"),
               (date(2026, 8, 21), "FEE_ISSUES"), (date(2026, 9, 30), "TRANSFERRED"), (date(2026, 10, 16), "ACADEMIC"),
               (date(2026, 11, 13), "RELOCATED"), (date(2026, 11, 27), "OTHER")]
    for s, (d, reason) in zip(pool, leavers):
        if d <= today:
            api.ok("POST", "student", f"/api/students/{s['studentId']}/exit", {"exitDate": d.isoformat(), "exitReason": reason})
            print(".", end="", flush=True)

    # ── class capacities: most classes comfortably filled, a few full, one over, a few under-filled ──
    print("\nenrollment: class capacities", flush=True)
    on_roll = [s for s in api.ok("GET", "student", "/api/students") if s["status"] == "ACTIVE"]
    counts = {}
    for s in on_roll:
        if s["admissionNumber"].startswith("DEMO") and s.get("section"):
            key = (str(s["gradeLevel"]), s["section"].upper())
            counts[key] = counts.get(key, 0) + 1
    special = {("1", "A"): "over", ("3", "A"): "full", ("6", "B"): "full", ("9", "A"): "full",
               ("4", "B"): "under", ("8", "B"): "under", ("10", "A"): "under"}
    for (g, sec), n in sorted(counts.items(), key=lambda kv: (int(kv[0][0]), kv[0][1])):
        kind = special.get((g, sec), "ok")
        cap = {"over": max(1, n - 1), "full": n, "under": max(n * 2 + 1, n + 3), "ok": n + 1}[kind]
        c = api.ok("POST", "student", "/api/class-capacities", {"gradeLevel": g, "section": sec, "capacity": cap})
        M["class_capacities"].append(c["classCapacityId"])
    save()


def seed_exceptions(api, M, today, save):
    """Tidy the demo so the Exceptions page shows a realistic, short list instead of gaps in the seed itself:
    drivers for two of the three vehicles, fee invoices for students admitted this year (3 left un-invoiced),
    two new students without a parent phone, one bus rider who left but is still assigned, one recent failed payment."""
    rnd = random.Random(23)
    M.setdefault("drivers", [])
    students = {s["studentId"]: s for s in api.ok("GET", "student", "/api/students")}
    demo = [students[i] for i in M["students"] if i in students]

    # ── drivers for routes A and B (route C's van keeps none) ──
    print("exceptions: drivers ", end="", flush=True)
    routes = sorted((api.ok("GET", "transport", f"/api/transport-routes/{rid}") for rid in M["routes"]), key=lambda r: r["routeName"])
    for r, (name, lic, phone) in zip(routes[:2], [("Ramesh Gowda", "KA0120190004521", "9845012345"),
                                                  ("Suresh Naik", "KA0520170007834", "9845098765")]):
        d = api.ok("POST", "transport", "/api/drivers", {"fullName": f"{name} (demo)", "licenseNumber": lic,
                                                         "contactNumber": phone, "employmentStatus": "ACTIVE"})
        M["drivers"].append(d["driverId"])
        v = r["vehicle"]
        api.ok("PUT", "transport", f"/api/vehicles/{v['vehicleId']}", {"registrationNumber": v["registrationNumber"], "capacity": v["capacity"],
                                                                      "vehicleType": v["vehicleType"], "status": v["status"], "driver": {"driverId": d["driverId"]}})
        print(".", end="", flush=True)
    save()

    # ── fee structures by grade + term (tuition) ──
    structures = [s for s in api.ok("GET", "payment", "/api/fee-structures") if s["feeStructureId"] in M["fee_structures"]]
    tuition = {}
    for s in structures:
        if s["feeType"] == "TUITION":
            tuition.setdefault(s["gradeLevel"], []).append(s)

    def invoice_terms(sid, grade, admitted):
        """Tuition for every term due after (admission - 60 days); terms already due are paid."""
        for st in sorted(tuition.get(str(grade), []), key=lambda x: x["dueDate"]):
            due = date.fromisoformat(st["dueDate"])
            if due < admitted - timedelta(days=60):
                continue
            inv = api.ok("POST", "payment", f"/api/fee-invoices?studentId={sid}&feeStructureId={st['feeStructureId']}", {
                "invoiceDate": min(today, max(admitted, due - timedelta(days=20))).isoformat(), "dueDate": due.isoformat(), "status": "UNPAID"})
            M["invoices"].append(inv["invoiceId"])
            if due <= today:
                paid_on = min(today, max(admitted, due - timedelta(days=2)))
                t = api.ok("POST", "payment", f"/api/payment-transactions?invoiceId={inv['invoiceId']}", {
                    "paymentDate": paid_on.isoformat(), "paymentMode": "UPI", "amountPaid": inv["totalAmount"],
                    "referenceNumber": f"DEMO-{inv['invoiceId']}", "status": "SUCCESS"})
                M["transactions"].append(t["transactionId"])
                api.ok("PUT", "payment", f"/api/fee-invoices/{inv['invoiceId']}", {
                    "invoiceDate": inv["invoiceDate"], "dueDate": inv["dueDate"], "totalAmount": inv["totalAmount"],
                    "discountApplied": inv["discountApplied"], "status": "PAID"})

    # ── invoice this year's new admissions, except the last 3 ──
    print("\nexceptions: invoices ", end="", flush=True)
    invoiced = {i["studentId"] for i in api.ok("GET", "payment", "/api/fee-invoices")}
    missing = sorted((s for s in demo if s["status"] == "ACTIVE" and s["studentId"] not in invoiced), key=lambda s: s["admissionDate"])
    for s in missing[:-3]:
        invoice_terms(s["studentId"], s["gradeLevel"], date.fromisoformat(s["admissionDate"]))
        print(".", end="", flush=True)
    save()

    # ── two new students whose parent phone was never entered ──
    print("\nexceptions: students without a parent phone", flush=True)
    n0 = len(M["students"])
    for j, (first, last, grade, admitted) in enumerate([("Kavya", "Hegde", 3, date(2026, 11, 30)), ("Rahul", "Bose", 7, date(2026, 12, 2))]):
        if admitted > today:
            continue
        s = api.ok("POST", "student", "/api/students", {
            "firstName": first, "lastName": last, "dateOfBirth": date(2026 - (grade + 5), 3 + j, 11).isoformat(), "gender": "Female" if j == 0 else "Male",
            "admissionNumber": f"DEMO{AY[2:4]}{n0 + j + 1:03d}", "admissionDate": admitted.isoformat(),
            "gradeLevel": str(grade), "section": "B", "status": "ACTIVE"})
        M["students"].append(s["studentId"])
        invoice_terms(s["studentId"], grade, admitted)
    save()

    # ── a bus rider who left last week, assignment never ended ──
    assigned = [a["studentId"] for a in api.ok("GET", "transport", "/api/transport-assignments") if a["studentId"] in M["students"]]
    rider = next((students[sid] for sid in sorted(assigned) if students.get(sid, {}).get("status") == "ACTIVE"), None)
    exit_day = min(today, date(2026, 12, 5))
    if rider and exit_day >= date.fromisoformat(rider["admissionDate"]):
        api.ok("POST", "student", f"/api/students/{rider['studentId']}/exit", {"exitDate": exit_day.isoformat(), "exitReason": "RELOCATED"})
        print(f"exceptions: {rider['firstName']} {rider['lastName']} left on {exit_day} but stays on the bus list")

    # ── a failed online payment two days ago on an overdue invoice ──
    paid_ok = {t["invoice"]["invoiceId"] for t in api.ok("GET", "payment", "/api/payment-transactions")
               if t.get("status") == "SUCCESS" and t.get("invoice")}
    overdue = [i for i in api.ok("GET", "payment", "/api/fee-invoices") if i["invoiceId"] in M["invoices"]
               and i["status"] == "UNPAID" and i["invoiceId"] not in paid_ok and date.fromisoformat(i["dueDate"]) < today]
    if overdue:
        inv = rnd.choice(overdue)
        t = api.ok("POST", "payment", f"/api/payment-transactions?invoiceId={inv['invoiceId']}", {
            "paymentDate": (today - timedelta(days=2)).isoformat(), "paymentMode": "CARD", "amountPaid": inv["totalAmount"],
            "referenceNumber": f"DEMO-FAIL2-{inv['invoiceId']}", "status": "FAILURE"})
        M["transactions"].append(t["transactionId"])
    save()


DEMO_STAFF = [
    # code, first, last, gender, type, department, designation, joined, (left, reason) or None
    ("T01", "Sushma", "Rao", "Female", "TEACHING", "Administration", "Principal", date(2015, 6, 1), None),
    ("T02", "Venkat", "Iyer", "Male", "TEACHING", "Science", "Head of Department", date(2016, 6, 1), None),
    ("T03", "Lakshmi", "Nair", "Female", "TEACHING", "Mathematics", "Senior Teacher", date(2017, 6, 12), None),
    ("T04", "Farhan", "Sheikh", "Male", "TEACHING", "Languages", "Teacher", date(2018, 6, 4), None),
    ("T05", "Deepa", "Kulkarni", "Female", "TEACHING", "Primary", "Teacher", date(2019, 6, 3), None),
    ("T06", "Ritu", "Malhotra", "Female", "TEACHING", "Primary", "Teacher", date(2019, 7, 1), None),
    ("T07", "Arvind", "Menon", "Male", "TEACHING", "Social Studies", "Teacher", date(2020, 6, 8), None),
    ("T08", "Kavitha", "Reddy", "Female", "TEACHING", "Computer Science", "Teacher", date(2021, 6, 14), None),
    ("T09", "Sanjay", "Patil", "Male", "TEACHING", "Physical Education", "Teacher", date(2021, 6, 14), None),
    ("T10", "Meera", "Joshi", "Female", "TEACHING", "Arts & Music", "Teacher", date(2022, 6, 6), None),
    ("T11", "Priya", "Das", "Female", "TEACHING", "Pre-Primary", "Teacher", date(2023, 6, 5), None),
    ("T12", "Naveen", "Gowda", "Male", "TEACHING", "Science", "Teacher", date(2026, 4, 1), None),
    ("T13", "Ananya", "Bhat", "Female", "TEACHING", "Mathematics", "Teacher", date(2026, 6, 10), None),
    ("T14", "Rohit", "Saxena", "Male", "TEACHING", "Languages", "Assistant Teacher", date(2026, 11, 16), None),
    ("T15", "Geeta", "Pillai", "Female", "TEACHING", "Science", "Senior Teacher", date(2005, 6, 1), (date(2026, 11, 30), "RETIRED")),
    ("T16", "Karan", "Mehta", "Male", "TEACHING", "Mathematics", "Teacher", date(2022, 6, 6), (date(2026, 8, 31), "RESIGNED")),
    ("T17", "Swati", "Chopra", "Female", "TEACHING", "Primary", "Teacher", date(2020, 6, 8), (date(2025, 12, 15), "RESIGNED")),
    ("N01", "Ramesh", "Kumar", "Male", "NON_TEACHING", "Accounts", "Accountant", date(2016, 4, 1), None),
    ("N02", "Sunitha", "Reddy", "Female", "NON_TEACHING", "Transport", "Transport Coordinator", date(2018, 4, 2), None),
    ("N03", "Ajay", "Verma", "Male", "NON_TEACHING", "Administration", "Receptionist", date(2019, 4, 1), None),
    ("N04", "Pooja", "Shetty", "Female", "NON_TEACHING", "Administration", "Office Manager", date(2017, 4, 3), None),
    ("N05", "Manjunath", "Hegde", "Male", "NON_TEACHING", "Support", "Support Staff", date(2020, 4, 1), None),
    ("N06", "Shobha", "Naidu", "Female", "NON_TEACHING", "Science", "Lab Assistant", date(2026, 7, 1), None),
]


def seed_staff(api, M, today, save):
    """Teachers and non-teaching staff: joining dates 2005-2026 (4 joined this year), 3 who left (2 this year, 1 last year)."""
    M.setdefault("staff", [])
    print("staff ", end="", flush=True)
    for k, (code, first, last, gender, typ, dept, desig, joined, exit_) in enumerate(DEMO_STAFF):
        if joined > today:
            continue
        s = api.ok("POST", "student", "/api/staff", {
            "employeeCode": f"DEMO-{code}", "firstName": first, "lastName": last, "gender": gender, "phone": f"98450{k + 1:05d}",
            "email": f"{first.lower()}.{last.lower()}@demo-school.example", "staffType": typ, "department": dept,
            "designation": desig, "joiningDate": joined.isoformat()})
        M["staff"].append(s["staffId"])
        if exit_ and exit_[0] <= today:
            api.ok("POST", "student", f"/api/staff/{s['staffId']}/exit", {"exitDate": exit_[0].isoformat(), "exitReason": exit_[1]})
        print(".", end="", flush=True)
    print()
    save()


def _pdf(title, lines):
    """A small, valid one-page PDF with a title and a few lines of text (no libraries needed)."""
    esc = lambda t: t.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
    text = "BT /F1 18 Tf 60 780 Td (" + esc(title) + ") Tj ET\n" + "".join(
        f"BT /F1 11 Tf 60 {740 - 18 * i} Td ({esc(l)}) Tj ET\n" for i, l in enumerate(lines))
    objs = ["<< /Type /Catalog /Pages 2 0 R >>", "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>",
            f"<< /Length {len(text.encode('latin-1'))} >>\nstream\n{text}endstream",
            "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"]
    out, offsets = b"%PDF-1.4\n", []
    for i, o in enumerate(objs, 1):
        offsets.append(len(out)); out += f"{i} 0 obj\n{o}\nendobj\n".encode("latin-1")
    xref = len(out)
    out += f"xref\n0 {len(objs) + 1}\n0000000000 65535 f \n".encode() + "".join(f"{o:010d} 00000 n \n" for o in offsets).encode()
    out += f"trailer\n<< /Size {len(objs) + 1} /Root 1 0 R >>\nstartxref\n{xref}\n%%EOF\n".encode()
    return out


def _xlsx(rows):
    """A minimal valid .xlsx with one sheet of text/number cells."""
    import io, zipfile
    from xml.sax.saxutils import escape
    def cell(r, c, v):
        ref = f"{chr(65 + c)}{r + 1}"
        return f'<c r="{ref}"><v>{v}</v></c>' if isinstance(v, (int, float)) else f'<c r="{ref}" t="inlineStr"><is><t>{escape(str(v))}</t></is></c>'
    sheet = "".join(f'<row r="{r + 1}">' + "".join(cell(r, c, v) for c, v in enumerate(row)) + "</row>" for r, row in enumerate(rows))
    files = {
        "[Content_Types].xml": '<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>',
        "_rels/.rels": '<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>',
        "xl/workbook.xml": '<?xml version="1.0" encoding="UTF-8"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Fees" sheetId="1" r:id="rId1"/></sheets></workbook>',
        "xl/_rels/workbook.xml.rels": '<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>',
        "xl/worksheets/sheet1.xml": f'<?xml version="1.0" encoding="UTF-8"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>{sheet}</sheetData></worksheet>',
    }
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as z:
        for name, xml in files.items(): z.writestr(name, xml)
    return buf.getvalue()


def _docx(title, paragraphs):
    """A minimal valid .docx with a heading and paragraphs."""
    import io, zipfile
    from xml.sax.saxutils import escape
    body = f'<w:p><w:r><w:rPr><w:b/><w:sz w:val="32"/></w:rPr><w:t>{escape(title)}</w:t></w:r></w:p>' + "".join(
        f"<w:p><w:r><w:t xml:space=\"preserve\">{escape(p)}</w:t></w:r></w:p>" for p in paragraphs)
    files = {
        "[Content_Types].xml": '<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>',
        "_rels/.rels": '<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>',
        "word/document.xml": f'<?xml version="1.0" encoding="UTF-8"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>{body}</w:body></w:document>',
    }
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as z:
        for name, xml in files.items(): z.writestr(name, xml)
    return buf.getvalue()


def _multipart(url, fields, filename, data, content_type):
    """POST multipart/form-data with one file; returns the JSON response."""
    import uuid
    boundary = uuid.uuid4().hex
    parts = b""
    for k, v in fields.items():
        parts += f'--{boundary}\r\nContent-Disposition: form-data; name="{k}"\r\n\r\n{v}\r\n'.encode()
    parts += (f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="{filename}"\r\n'
              f"Content-Type: {content_type}\r\n\r\n").encode() + data + f"\r\n--{boundary}--\r\n".encode()
    req = urllib.request.Request(url, data=parts, method="POST", headers={"Content-Type": f"multipart/form-data; boundary={boundary}"})
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return json.loads(r.read().decode())
    except urllib.error.HTTPError as e:
        sys.exit(f"\nupload {filename} failed: {e.code} {e.read().decode()[:300]}")


def seed_documents(api, M, today, save):
    """Five institution documents, one per category: three PDFs, a fee sheet (XLSX) and a staff handbook (DOCX)."""
    M.setdefault("documents", [])
    pdf, xlsx, docx = "application/pdf", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", \
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    docs = [
        ("POLICIES", "Fee Payment Policy 2026-27", "fee-payment-policy-2026-27.pdf", pdf,
         _pdf("Fee Payment Policy 2026-27", ["Fees are due on the 15th of April, July, October and January.",
                                             "A reminder is sent 7 days before the due date.", "Late payment: contact the accounts office.",
                                             "Sibling, merit and staff-child concessions apply as per policy."])),
        ("FEE_STRUCTURE", "Fee Structure 2026-27", "fee-structure-2026-27.xlsx", xlsx,
         _xlsx([["Grade", "Tuition per term", "Books", "Lab"], ["1-5", 12000, 3400, 0], ["6-8", 15000, 4400, 2500], ["9-10", 18000, 5000, 2500]])),
        ("TRANSPORT", "Bus Routes and Timings", "bus-routes-and-timings.pdf", pdf,
         _pdf("Bus Routes and Timings", ["Route A - North: pickup from 7:00 am", "Route B - East: pickup from 7:00 am",
                                         "Route C - South: pickup from 7:05 am", "Drop-off leaves school at 3:30 pm."])),
        ("ACADEMIC", "Academic Calendar 2026-27", "academic-calendar-2026-27.pdf", pdf,
         _pdf("Academic Calendar 2026-27", ["Term 1: 1 April - 30 September", "Term 2: 1 October - 31 March",
                                            "Independence Day: 15 August (holiday)", "Mid-term break: 19-23 October"])),
        ("HR_STAFF", "Staff Handbook", "staff-handbook.docx", docx,
         _docx("Staff Handbook", ["Working hours: 8:00 am to 4:00 pm, Monday to Friday.", "Leave requests go to the office manager.",
                                  "Report any transport or safety incident on the same day."])),
    ]
    print("documents ", end="", flush=True)
    for category, name, filename, ctype, data in docs:
        d = _multipart(api.u["student"] + "/api/documents", {"name": name, "category": category, "uploadedBy": "Demo data"}, filename, data, ctype)
        M["documents"].append(d["documentId"])
        print(".", end="", flush=True)
    print()
    save()


DEMO_INQUIRIES = [
    # parent, phone, child, grade, source, status path, lost reason / None, follow-up in N days / None, message
    ("Anjali Mehta", "9811100001", "Aarav Mehta", "1", "WEBSITE", ["CONTACTED", "VISIT_SCHEDULED"], None, 3, "Looking for Grade 1 next year. Is there a school bus from Hebbal?"),
    ("Rakesh Nair", "9811100002", "Diya Nair", "3", "WALK_IN", ["CONTACTED", "VISIT_SCHEDULED", "APPLIED"], None, 2, "Visited the campus; wants to know the fee structure."),
    ("Farah Khan", "9811100003", "Zoya Khan", "6", "REFERRAL", ["CONTACTED"], None, 0, "Referred by the Sharma family (Grade 6)."),
    ("Prakash Rao", "9811100004", "Vihaan Rao", "2", "PHONE", [], None, 1, "Called about mid-year admission."),
    ("Meenakshi Iyer", "9811100005", "Ananya Iyer", "9", "WEBSITE", ["CONTACTED", "LOST"], "Fees too high", None, "Asked about science lab facilities."),
    ("Vikram Singh", "9811100006", "Kabir Singh", "4", "SOCIAL", [], None, None, "Saw the annual day video on Instagram."),
    ("Sunita Reddy", "9811100007", "Ira Reddy", "1", "WALK_IN", ["CONTACTED", "VISIT_SCHEDULED", "APPLIED"], None, 5, None),
    ("Arjun Das", "9811100008", "Rohan Das", "7", "PHONE", ["CONTACTED", "LOST"], "Chose another school", None, "Relocating from Pune."),
    ("Kavya Joshi", "9811100009", "Myra Joshi", "2", "WEBSITE", ["CONTACTED"], None, 4, None),
    ("Deepak Menon", "9811100010", "Advik Menon", "5", "REFERRAL", ["CONTACTED", "VISIT_SCHEDULED"], None, 6, "Sibling already studies here (Grade 8)."),
    ("Lakshmi Pillai", "9811100011", "Navya Pillai", "1", "WEBSITE", [], None, None, "Do you have an after-school daycare?"),
    ("Sanjay Kulkarni", "9811100012", "Shaurya Kulkarni", "8", "WALK_IN", ["CONTACTED", "LOST"], "Distance / transport", None, None),
    ("Pooja Bhat", "9811100013", "Saanvi Bhat", "3", "PHONE", ["CONTACTED"], None, 2, "Wants a callback after 6 pm."),
    ("Manoj Shetty", "9811100014", "Reyansh Shetty", "10", "WEBSITE", ["CONTACTED", "LOST"], "No seat in the grade", None, "Board exam year transfer."),
    ("Geeta Chopra", "9811100015", "Kiara Chopra", "4", "SOCIAL", ["CONTACTED", "VISIT_SCHEDULED"], None, 8, None),
    ("Ravi Kapoor", "9811100016", "Ishaan Kapoor", "6", "WALK_IN", [], None, 0, "Walk-in on Saturday; brochure given."),
]


def seed_inquiries(api, M, today, save):
    """Admission enquiries for next academic year across sources and steps; a few admitted (linked to this year's
    new demo students), a few lost with reasons, follow-ups spread over the coming days."""
    M.setdefault("inquiries", [])
    staff = [api.ok("GET", "student", f"/api/staff/{i}") for i in M.get("staff", [])]
    owners = [s["staffId"] for s in staff if s["status"] == "ACTIVE" and s["designation"] in ("Office Manager", "Receptionist")]
    years = api.ok("GET", "student", "/api/academic-years")
    current = next(y for y in years if y["isCurrent"])["yearLabel"]
    nxt = sorted(y["yearLabel"] for y in years if y["yearLabel"] > current)
    target = nxt[0] if nxt else current
    print("inquiries ", end="", flush=True)
    for k, (parent, phone, child, grade, source, path, lost, follow, msg) in enumerate(DEMO_INQUIRIES):
        body = {"parentName": parent, "phone": phone, "childName": child, "gradeSought": grade, "academicYear": target, "source": source,
                "message": msg, "assignedStaffId": owners[k % len(owners)] if owners and k % 4 != 3 else None}
        v = api.ok("POST", "student", "/api/inquiries", body)
        iid = v["inquiry"]["inquiryId"]
        M["inquiries"].append(iid)
        for st in path:
            req = {"status": st, "note": None}
            if st == "VISIT_SCHEDULED": req["nextFollowUp"] = (today + timedelta(days=follow or 3)).isoformat()
            if st == "LOST": req["lostReason"] = lost
            api.ok("POST", "student", f"/api/inquiries/{iid}/status", req)
        if path and path[-1] not in ("LOST",) and path[-1] != "VISIT_SCHEDULED":
            api.ok("POST", "student", f"/api/inquiries/{iid}/activities", {"type": "CALL", "note": "Spoke to the parent; shared the fee structure.",
                                                                          "nextFollowUp": (today + timedelta(days=follow)).isoformat() if follow is not None else None})
        elif not path and follow is not None:
            api.ok("POST", "student", f"/api/inquiries/{iid}/activities", {"type": "NOTE", "note": "Call back as requested.",
                                                                          "nextFollowUp": (today + timedelta(days=follow)).isoformat()})
        print(".", end="", flush=True)
    # this year's admissions that came through enquiries (linked to the demo students admitted this year)
    students = {s["studentId"]: s for s in api.ok("GET", "student", "/api/students")}
    new_ones = [students[i] for i in M["students"] if i in students and students[i]["status"] == "ACTIVE"
                and students[i]["admissionDate"] >= current[:4] + "-04-01"][:5]
    for k, s in enumerate(new_ones):
        v = api.ok("POST", "student", "/api/inquiries", {
            "parentName": f"Parent of {s['firstName']}", "phone": f"98112000{k + 1:02d}", "childName": f"{s['firstName']} {s['lastName']}",
            "gradeSought": str(s["gradeLevel"]), "academicYear": current, "source": ["WEBSITE", "REFERRAL", "WALK_IN", "PHONE", "WEBSITE"][k],
            "assignedStaffId": owners[0] if owners else None})
        iid = v["inquiry"]["inquiryId"]
        M["inquiries"].append(iid)
        api.ok("POST", "student", f"/api/inquiries/{iid}/status", {"status": "CONTACTED"})
        api.ok("POST", "student", f"/api/inquiries/{iid}/admitted", {"studentId": s["studentId"]})
        print(".", end="", flush=True)
    print()
    save()


def remove(api):
    if not os.path.exists(MANIFEST):
        sys.exit("No demo_manifest.json - nothing to remove.")
    M = json.load(open(MANIFEST))
    order = [("trip_statuses", "transport", "/api/student-trip-status/"), ("trips", "transport", "/api/trip-sessions/"),
             ("expenses", "transport", "/api/vehicle-expenses/"), ("incidents", "transport", "/api/incidents/"),
             ("pings", "transport", "/api/vehicle-tracking/"),
             ("transactions", "payment", "/api/payment-transactions/"), ("invoices", "payment", "/api/fee-invoices/"),
             ("discounts", "payment", "/api/discount-policies/"), ("fee_structures", "payment", "/api/fee-structures/"),
             ("assignments", "transport", "/api/transport-assignments/"), ("routes", "transport", "/api/transport-routes/"),
             ("vehicles", "transport", "/api/vehicles/"), ("tickets", "notification", "/api/tickets/"),
             ("class_capacities", "student", "/api/class-capacities/"), ("drivers", "transport", "/api/drivers/"), ("staff", "student", "/api/staff/"), ("documents", "student", "/api/documents/"), ("inquiries", "student", "/api/inquiries/")]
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
    ap.add_argument("--add-transport-ops", action="store_true",
                    help="add trips, pickups, expenses, incidents and GPS pings to an existing demo seed")
    ap.add_argument("--add-enrollment-data", action="store_true",
                    help="add spread admissions, leavers and class capacities to an existing demo seed")
    ap.add_argument("--add-exceptions-data", action="store_true",
                    help="add drivers, missing invoices and a few realistic exceptions to an existing demo seed")
    ap.add_argument("--add-staff-data", action="store_true",
                    help="add demo teachers and non-teaching staff to an existing demo seed")
    ap.add_argument("--add-documents-data", action="store_true",
                    help="upload five demo institution documents to an existing demo seed")
    ap.add_argument("--add-inquiries-data", action="store_true",
                    help="add demo admission enquiries to an existing demo seed")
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
    if a.add_transport_ops:
        if not os.path.exists(MANIFEST):
            sys.exit("No demo_manifest.json - run the full seed instead.")
        M = json.load(open(MANIFEST))
        if M.get("trips"):
            sys.exit("Transport operations are already seeded.")
        seed_transport_ops(api, M, date.fromisoformat(a.today), lambda: json.dump(M, open(MANIFEST, "w"), indent=1))
        print("added: " + ", ".join(f"{len(M[k])} {k}" for k in ("trips", "trip_statuses", "expenses", "incidents", "pings")))
        return
    if a.add_enrollment_data:
        if not os.path.exists(MANIFEST):
            sys.exit("No demo_manifest.json - run the full seed instead.")
        M = json.load(open(MANIFEST))
        if M.get("class_capacities"):
            sys.exit("Enrollment data is already seeded.")
        n = len(M["students"])
        seed_enrollment(api, M, date.fromisoformat(a.today), lambda: json.dump(M, open(MANIFEST, "w"), indent=1))
        print(f"added: {len(M['students']) - n} students, {len(M['class_capacities'])} class capacities, leavers and spread admissions")
        return
    if a.add_exceptions_data:
        if not os.path.exists(MANIFEST):
            sys.exit("No demo_manifest.json - run the full seed instead.")
        M = json.load(open(MANIFEST))
        if M.get("drivers"):
            sys.exit("Exceptions data is already seeded.")
        seed_exceptions(api, M, date.fromisoformat(a.today), lambda: json.dump(M, open(MANIFEST, "w"), indent=1))
        print("added: demo drivers, invoices for new admissions, students without a parent phone, a leaver on the bus, a failed payment")
        return
    if a.add_staff_data:
        if not os.path.exists(MANIFEST):
            sys.exit("No demo_manifest.json - run the full seed instead.")
        M = json.load(open(MANIFEST))
        if M.get("staff"):
            sys.exit("Staff data is already seeded.")
        seed_staff(api, M, date.fromisoformat(a.today), lambda: json.dump(M, open(MANIFEST, "w"), indent=1))
        print(f"added: {len(M['staff'])} staff")
        return
    if a.add_documents_data:
        if not os.path.exists(MANIFEST):
            sys.exit("No demo_manifest.json - run the full seed instead.")
        M = json.load(open(MANIFEST))
        if M.get("documents"):
            sys.exit("Documents are already seeded.")
        seed_documents(api, M, date.fromisoformat(a.today), lambda: json.dump(M, open(MANIFEST, "w"), indent=1))
        print(f"added: {len(M['documents'])} documents")
        return
    if a.add_inquiries_data:
        if not os.path.exists(MANIFEST):
            sys.exit("No demo_manifest.json - run the full seed instead.")
        M = json.load(open(MANIFEST))
        if M.get("inquiries"):
            sys.exit("Enquiries are already seeded.")
        seed_inquiries(api, M, date.fromisoformat(a.today), lambda: json.dump(M, open(MANIFEST, "w"), indent=1))
        print(f"added: {len(M['inquiries'])} enquiries")
        return
    if os.path.exists(MANIFEST):
        sys.exit("demo_manifest.json exists - demo data is already seeded. Run with --remove first.")
    M = seed(api, a.students, date.fromisoformat(a.today))
    print("created: " + ", ".join(f"{len(v)} {k}" for k, v in M.items()))
    print(f"manifest: {MANIFEST}")


if __name__ == "__main__":
    main()
