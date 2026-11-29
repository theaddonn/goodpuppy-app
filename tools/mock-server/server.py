#!/usr/bin/env python3
"""Local mock of the GoodPuppy backend (PocketBase + /api/gp/* routes).

Standard library only. All state is in memory. See README.md.
Business rules marked ASSUMED cannot be derived from the web client.
"""

import argparse
import base64
import hashlib
import hmac
import json
import os
import queue
import re
import secrets
import sys
import threading
import traceback
from datetime import datetime, timedelta, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, unquote, urlsplit

MAX_MEMBERS = 6
INVITE_HOURS = 48
JWT_SECRET = b"goodpuppy-mock-not-a-secret"
JWT_EXP = 4102444800  # 2100-01-01; the JS SDK treats non-JWT or expired tokens as logged out
USERS_COLLECTION_ID = "_pb_users_auth_"
SEED_PASSWORD = "password123"
ID_ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"
CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
LABEL_KEYS = ("owner_label", "owner_plural", "puppy_label", "puppy_plural")
SCENARIOS = ("default", "empty", "trio")

# The web client maps these to its own strings by regex; keep the wording.
E_FUNDS = "No te alcanzan los PuppyPoints."
E_BALANCE = "Saldo insuficiente."
E_OWN_CODE = "Ese es tu propio código de invitación."
E_HAS_PAIR = "Ya tienes una pareja."
E_OWNER_ONLY = "Solo un Owner puede hacer esto."
E_PUPPY_ONLY = "Solo un Puppy puede pedir canjes."
E_ROLES = "El grupo necesita al menos un Owner y un Puppy."
E_FULL = "El grupo está lleno."
E_PROMOTE_FIRST = "Antes de salir, asciende a otra persona a Owner."
E_RESOLVED = "Este canje ya fue resuelto."
E_NOT_ACTIVE = "La pareja no está activa."
E_PASSWORD = "Contraseña incorrecta."
E_CODE = "Código inválido o vencido."
E_UNAVAILABLE = "Esta recompensa no está disponible."
E_INVALID = "Datos inválidos."
E_FORBIDDEN = "No tienes permiso para hacer esto."
E_NOT_FOUND = "The requested resource wasn't found."
E_UNAUTHORIZED = "The request requires valid record authorization token."


class ApiError(Exception):
    def __init__(self, message, status=400, data=None):
        super().__init__(message)
        self.status = status
        self.message = message
        self.data = data or {}


def fmt_time(dt):
    return dt.strftime("%Y-%m-%d %H:%M:%S.") + "%03dZ" % (dt.microsecond // 1000)


def utcnow():
    return datetime.now(timezone.utc)


def new_id():
    return "".join(secrets.choice(ID_ALPHABET) for _ in range(15))


def fixed_id(name):
    return (name + "0" * 15)[:15]


def b64url(raw):
    return base64.urlsafe_b64encode(raw).rstrip(b"=").decode()


def make_token(user_id):
    """Deterministic JWT, so seeded logins survive a reset and a restart."""
    payload = {"collectionId": USERS_COLLECTION_ID, "exp": JWT_EXP, "id": user_id,
               "refreshable": True, "type": "auth"}
    head = b64url(b'{"alg":"HS256","typ":"JWT"}')
    body = b64url(json.dumps(payload, separators=(",", ":")).encode())
    sig = b64url(hmac.new(JWT_SECRET, f"{head}.{body}".encode(), hashlib.sha256).digest())
    return f"{head}.{body}.{sig}"


def token_user_id(token):
    try:
        body = token.split(".")[1]
        uid = json.loads(base64.urlsafe_b64decode(body + "=" * (-len(body) % 4)))["id"]
        if not hmac.compare_digest(make_token(uid).encode(), token.encode()):
            return None
        return uid
    except Exception:
        return None


def text_field(body, key, limit, required=False):
    value = body.get(key, "")
    if not isinstance(value, str):
        raise ApiError(E_INVALID)
    value = value.strip()
    if len(value) > limit or (required and not value):
        raise ApiError(E_INVALID)
    return value


def int_field(body, key):
    value = body.get(key)
    if isinstance(value, bool) or not isinstance(value, (int, float)) or value != int(value):
        raise ApiError(E_INVALID)
    if abs(value) > 10**9:
        raise ApiError(E_INVALID)
    return int(value)


def normalize_code(code):
    return re.sub(r"[^A-Z0-9]", "", str(code).strip().upper())


class Client:
    """One open SSE connection."""

    def __init__(self):
        self.id = "".join(secrets.choice(ID_ALPHABET) for _ in range(40))
        self.queue = queue.Queue()
        self.user_id = None
        self.subscriptions = []


class Store:
    def __init__(self):
        self.lock = threading.RLock()
        self.clients = {}
        self.last_time = utcnow()
        self.reset("default")

    # ----- seeding -----

    def reset(self, scenario):
        if scenario not in SCENARIOS:
            raise ApiError("Unknown scenario. Use one of: " + ", ".join(SCENARIOS))
        self.scenario = scenario
        self.users = {}
        self.pairs = {}
        self.members = {}  # user id -> membership (one group at a time)
        self.ledger = {}
        self.redemptions = {}
        self.rewards = {}
        # Drop realtime connections, like a server restart; SDKs reconnect.
        for client in self.clients.values():
            client.queue.put(None)
        self.clients.clear()

        now = utcnow()

        def ago(**kw):
            return now - timedelta(**kw)

        def user(key, email, name, avatar):
            return self.add_user(email, SEED_PASSWORD, name, avatar, "en", fixed_id(key))["id"]

        owner = user("useralex", "owner@test.local", "Alex", "p2")
        puppy = user("userluna", "puppy@test.local", "Luna", "p1")
        user("userlone", "lone@test.local", "Robin", "p4")
        host = user("userhost", "host@test.local", "Sam", "p3")

        # A second, pending group with a known invite code.
        pending = self.add_pair(fixed_id("pairpending"))
        self.add_member(host, pending["id"], "owner")
        pending.update(invite_code="TESTCODE", invite_by=host,
                       invite_expires=fmt_time(now + timedelta(hours=INVITE_HOURS)))

        pair = self.add_pair(fixed_id("pairmain"))
        pid = pair["id"]
        pair["status"] = "active"
        self.add_member(owner, pid, "owner")
        self.add_member(puppy, pid, "puppy")
        puppy2 = None
        if scenario == "trio":
            puppy2 = user("usermilo", "puppy2@test.local", "Milo", "p3")
            self.add_member(puppy2, pid, "puppy")
        if scenario == "empty":
            return

        def reward(key, title, desc, cost, active, created):
            rid = fixed_id(key)
            self.rewards[rid] = {"id": rid, "pair": pid, "title": title, "description": desc,
                                 "cost": cost, "active": active, "created": fmt_time(created)}
            return rid

        def entry(key, who, amount, reason, created, kind="manual"):
            eid = fixed_id(key)
            self.ledger[eid] = {"id": eid, "pair": pid, "type": kind, "reason": reason,
                                "amount": amount, "created": fmt_time(created), "puppy": who}

        walk = reward("rewardwalk", "Extra walk", "Twenty more minutes in the park", 20, True,
                      ago(days=9, minutes=4))
        movie = reward("rewardmovie", "Movie night", "You pick the film and the snacks", 60, True,
                       ago(days=9, minutes=3))
        reward("rewardbreakfast", "Breakfast in bed", "Pancakes included", 150, True,
               ago(days=9, minutes=2))
        reward("rewardspa", "Spa day", "Coming back soon", 300, False, ago(days=9, minutes=1))

        entry("entry1", puppy, 50, "Cleaned the whole kitchen", ago(days=8))
        entry("entry2", puppy, 30, "Cooked dinner", ago(days=4))
        entry("entry3", puppy, -10, "Forgot to water the plants", ago(days=3))
        entry("entry4", puppy, -20, "Canje: Extra walk", ago(days=1, minutes=5), "redemption")
        entry("entry5", puppy, 40, "Walked the dog in the rain", ago(days=1))
        entry("entry6", puppy, 15, "Did the dishes", ago(minutes=2))
        if puppy2:
            entry("entry7", puppy2, 35, "Took out the trash all week", ago(days=2))
            entry("entry8", puppy2, 10, "Made the bed", ago(minutes=1))

        def redemption(key, who, reward_id, status, created, updated):
            rid = fixed_id(key)
            item = self.rewards[reward_id]
            self.redemptions[rid] = {
                "id": rid, "pair": pid, "status": status, "requested_by": who, "puppy": who,
                "reward": reward_id, "reward_title": item["title"], "cost": item["cost"],
                "created": fmt_time(created), "updated": fmt_time(updated)}

        redemption("redemptionold", puppy, walk, "approved", ago(days=1, hours=1),
                   ago(days=1, minutes=5))
        redemption("redemptionnew", puppy, movie, "requested", ago(minutes=1), ago(minutes=1))

    # ----- primitives -----

    def stamp(self):
        """Strictly increasing timestamp, so sorting by created is stable."""
        now = utcnow()
        if now <= self.last_time + timedelta(milliseconds=1):
            now = self.last_time + timedelta(milliseconds=1)
        self.last_time = now
        return fmt_time(now)

    def add_user(self, email, password, name, avatar, lang, uid=None):
        uid = uid or new_id()
        stamp = self.stamp()
        self.users[uid] = {"id": uid, "email": email, "password": password, "name": name,
                           "avatar_key": avatar, "lang": lang, "created": stamp, "updated": stamp}
        return self.users[uid]

    def add_pair(self, pid=None):
        pid = pid or new_id()
        self.pairs[pid] = {"id": pid, "status": "pending", "currency": "PuppyPoints",
                           **{k: "" for k in LABEL_KEYS},
                           "invite_code": "", "invite_expires": "", "invite_by": ""}
        return self.pairs[pid]

    def add_member(self, uid, pid, role):
        self.members[uid] = {"id": new_id(), "user": uid, "pair": pid, "role": role}
        return self.members[uid]

    def new_invite(self, pair, by):
        pair["invite_code"] = "".join(secrets.choice(CODE_ALPHABET) for _ in range(8))
        pair["invite_expires"] = fmt_time(utcnow() + timedelta(hours=INVITE_HOURS))
        pair["invite_by"] = by

    def pair_members(self, pid):
        return [m for m in self.members.values() if m["pair"] == pid]

    def balance(self, pid, uid):
        return sum(e["amount"] for e in self.ledger.values()
                   if e["pair"] == pid and e["puppy"] == uid)

    def membership(self, uid):
        member = self.members.get(uid)
        if not member:
            raise ApiError("No perteneces a ningún grupo.")
        return member, self.pairs[member["pair"]]

    def owner_membership(self, uid):
        member, pair = self.membership(uid)
        if member["role"] != "owner":
            raise ApiError(E_OWNER_ONLY)
        return member, pair

    # ----- serialisation -----

    def user_record(self, uid):
        u = self.users[uid]
        return {"collectionId": USERS_COLLECTION_ID, "collectionName": "users", "id": u["id"],
                "email": u["email"], "emailVisibility": False, "verified": False,
                "name": u["name"], "avatar_key": u["avatar_key"], "lang": u["lang"],
                "created": u["created"], "updated": u["updated"]}

    @staticmethod
    def record(collection, item):
        out = {k: v for k, v in item.items() if k != "pair"}
        return {"collectionId": "pbc_" + collection, "collectionName": collection, **out}

    def pair_record(self, pair):
        return {k: v for k, v in pair.items() if k != "invite_by"}

    def member_view(self, member):
        u = self.users[member["user"]]
        puppy = member["role"] == "puppy"
        return {"id": u["id"], "name": u["name"], "avatar_key": u["avatar_key"],
                "role": member["role"],
                "balance": self.balance(member["pair"], u["id"]) if puppy else 0}

    def state(self, uid):
        member = self.members.get(uid)
        if not member:
            u = self.users[uid]
            me = {"id": uid, "name": u["name"], "avatar_key": u["avatar_key"],
                  "role": None, "balance": 0}
            return {"pair": None, "role": None, "me": me, "members": [], "balance": 0,
                    "pending": 0}
        pid = member["pair"]
        me = self.member_view(member)
        pending = sum(1 for r in self.redemptions.values()
                      if r["pair"] == pid and r["status"] == "requested")
        return {"pair": self.pair_record(self.pairs[pid]), "role": member["role"], "me": me,
                "members": [self.member_view(m) for m in self.pair_members(pid)],
                "balance": me["balance"], "pending": pending}

    # ----- realtime -----

    def publish(self, pid, collection, action, record):
        """Send an event to subscribers who are currently members of the group."""
        data = json.dumps({"action": action, "record": record}, separators=(",", ":"))
        wanted = {f"{collection}/*", f"{collection}/{record['id']}", collection}
        for client in self.clients.values():
            member = self.members.get(client.user_id)
            if not member or member["pair"] != pid:
                continue
            for topic in client.subscriptions:
                if topic.split("?")[0] in wanted:
                    client.queue.put(f"id:{client.id}\nevent:{topic}\ndata:{data}\n\n")

    def publish_record(self, collection, action, item):
        self.publish(item["pair"], collection, action, self.record(collection, item))

    def publish_pair(self, pair, action="update"):
        record = {"collectionId": "pbc_pairs", "collectionName": "pairs", **self.pair_record(pair)}
        self.publish(pair["id"], "pairs", action, record)

    def publish_member(self, member, action):
        record = {"collectionId": "pbc_members", "collectionName": "members", **member}
        self.publish(member["pair"], "members", action, record)

    # ----- users -----

    def sign_up(self, body):
        errors = {}

        def bad(field, code, message):
            errors.setdefault(field, {"code": code, "message": message})

        email = str(body.get("email") or "").strip().lower()
        password = str(body.get("password") or "")
        name = str(body.get("name") or "").strip()
        avatar = str(body.get("avatar_key") or "p1")
        lang = str(body.get("lang") or "es")
        if not re.fullmatch(r"[^@\s]+@[^@\s]+\.[^@\s]+", email):
            bad("email", "validation_is_email", "Must be a valid email address.")
        elif any(u["email"] == email for u in self.users.values()):
            bad("email", "validation_not_unique", "Value must be unique.")
        if len(password) < 8:
            bad("password", "validation_min_text_constraint", "Must be at least 8 character(s).")
        if body.get("passwordConfirm") != password:
            bad("passwordConfirm", "validation_values_mismatch", "Values don't match.")
        if not name or len(name) > 40:
            bad("name", "validation_required", "Cannot be blank.")
        if avatar not in ("p1", "p2", "p3", "p4"):
            bad("avatar_key", "validation_invalid_value", "Invalid value.")
        if errors:
            raise ApiError("Failed to create record.", 400, errors)
        user = self.add_user(email, password, name, avatar, lang)
        return self.user_record(user["id"])

    def auth_response(self, uid):
        return {"token": make_token(uid), "record": self.user_record(uid)}

    def auth_with_password(self, body):
        identity = str(body.get("identity") or "").strip().lower()
        password = body.get("password")
        for user in self.users.values():
            if user["email"] == identity and user["password"] == password:
                return self.auth_response(user["id"])
        raise ApiError("Failed to authenticate.")

    def update_user(self, uid, target, body):
        if target != uid:
            raise ApiError(E_NOT_FOUND, 404)
        user = self.users[uid]
        for key in ("name", "avatar_key", "lang"):
            if key in body:
                user[key] = text_field(body, key, 40, required=True)
        user["updated"] = self.stamp()
        if uid in self.members and ("name" in body or "avatar_key" in body):
            self.publish_member(self.members[uid], "update")
        return self.user_record(uid)

    # ----- records -----

    def visible(self, uid, collection):
        member = self.members.get(uid)
        if not member:
            return []
        source = {"ledger": self.ledger, "redemptions": self.redemptions,
                  "rewards": self.rewards}[collection]
        return [item for item in source.values() if item["pair"] == member["pair"]]

    def list_records(self, uid, collection, query):
        def param(name, default=""):
            return query.get(name, [default])[0]

        items = [self.record(collection, i) for i in self.visible(uid, collection)]
        bad_query = ApiError("Something went wrong while processing your request.")
        for clause in filter(None, (c.strip() for c in param("filter").split("&&"))):
            match = re.fullmatch(r"\(?\s*(\w+)\s*(!?=)\s*(\"[^\"]*\"|'[^']*'|true|false|-?\d+)\s*\)?",
                                 clause)
            if not match or (items and match[1] not in items[0]):
                raise bad_query
            field, op, raw = match.groups()
            if raw[0] in "\"'":
                value = raw[1:-1]
            elif raw in ("true", "false"):
                value = raw == "true"
            else:
                value = int(raw)
            items = [i for i in items if (i[field] == value) == (op == "=")]
        for key in reversed([s.strip() for s in param("sort").split(",") if s.strip()]):
            field = key.lstrip("+-")
            if items and field not in items[0]:
                raise bad_query
            items.sort(key=lambda i: i[field], reverse=key.startswith("-"))
        try:
            page = max(int(param("page", "1")), 1)
            per_page = int(param("perPage", "30"))
        except ValueError:
            raise bad_query
        per_page = min(per_page, 1000) if per_page > 0 else 30
        total = len(items)
        skip_total = param("skipTotal") in ("1", "true")
        return {"page": page, "perPage": per_page,
                "totalItems": -1 if skip_total else total,
                "totalPages": -1 if skip_total else (total + per_page - 1) // per_page,
                "items": items[(page - 1) * per_page:page * per_page]}

    def get_record(self, uid, collection, rid):
        for item in self.visible(uid, collection):
            if item["id"] == rid:
                return self.record(collection, item)
        raise ApiError(E_NOT_FOUND, 404)

    # ----- invites and groups -----

    def find_invite(self, code):
        code = normalize_code(code)
        for pair in self.pairs.values():
            if code and pair["invite_code"] == code and pair["invite_expires"] > fmt_time(utcnow()):
                return pair
        return None

    def free_role(self, pair):
        roles = {m["role"] for m in self.pair_members(pair["id"])}
        return "owner" if "owner" not in roles else "puppy"

    def invite_info(self, code):
        pair = self.find_invite(code)
        if not pair:
            raise ApiError(E_CODE, 404)
        members = self.pair_members(pair["id"])
        by = next((m for m in members if m["user"] == pair["invite_by"]), members[0])
        inviter = self.users[by["user"]]
        return {"inviter": {"name": inviter["name"], "avatar_key": inviter["avatar_key"],
                            "role": by["role"]},
                "free_role": self.free_role(pair),
                "labels": {"owner": pair["owner_label"], "puppy": pair["puppy_label"]}}

    def gp_pairs_create(self, uid, body):
        role = body.get("role")
        if role not in ("owner", "puppy"):
            raise ApiError(E_INVALID)
        if uid in self.members:
            raise ApiError(E_HAS_PAIR)
        pair = self.add_pair()
        self.add_member(uid, pair["id"], role)
        self.new_invite(pair, uid)

    def gp_pairs_join(self, uid, body):
        pair = self.find_invite(body.get("code", ""))
        if not pair:
            raise ApiError(E_CODE)
        current = self.members.get(uid)
        if current:
            if current["pair"] == pair["id"]:
                raise ApiError(E_OWN_CODE)
            if len(self.pair_members(current["pair"])) > 1:
                raise ApiError(E_HAS_PAIR)
        if len(self.pair_members(pair["id"])) >= MAX_MEMBERS:
            raise ApiError(E_FULL)
        role = self.free_role(pair)
        if current:  # a pending invitation of their own is cancelled
            del self.members[uid]
            self.delete_pair(current["pair"])
        member = self.add_member(uid, pair["id"], role)
        if pair["status"] == "pending":
            pair["status"] = "active"
        pair.update(invite_code="", invite_expires="", invite_by="")  # ASSUMED: single use
        self.publish_member(member, "create")
        self.publish_pair(pair)

    def gp_pairs_regenerate(self, uid, body):
        member, pair = self.membership(uid)
        if pair["status"] != "pending" and member["role"] != "owner":
            raise ApiError(E_OWNER_ONLY)
        if len(self.pair_members(pair["id"])) >= MAX_MEMBERS:
            raise ApiError(E_FULL)
        self.new_invite(pair, uid)
        self.publish_pair(pair)

    def gp_pairs_settings(self, uid, body):
        _, pair = self.owner_membership(uid)
        changes = {}
        if "currency" in body:
            changes["currency"] = text_field(body, "currency", 20) or "PuppyPoints"
        for key in LABEL_KEYS:
            if key in body:
                changes[key] = text_field(body, key, 20)
        pair.update(changes)
        self.publish_pair(pair)

    def gp_pairs_status(self, uid, body):
        _, pair = self.owner_membership(uid)
        status = body.get("status")
        if status not in ("active", "paused"):
            raise ApiError(E_INVALID)
        if pair["status"] == "pending":
            raise ApiError(E_NOT_ACTIVE)
        pair["status"] = status
        self.publish_pair(pair)

    def gp_members_promote(self, uid, body):
        _, pair = self.owner_membership(uid)
        members = self.pair_members(pair["id"])
        target = next((m for m in members if m["user"] == body.get("user_id")), None)
        if not target or target["role"] != "puppy":
            raise ApiError(E_INVALID)
        if sum(1 for m in members if m["role"] == "puppy") < 2:
            raise ApiError(E_ROLES)
        target["role"] = "owner"
        self.publish_member(target, "update")

    def check_can_leave(self, uid):
        member = self.members.get(uid)
        if not member or member["role"] != "owner":
            return
        members = self.pair_members(member["pair"])
        if len(members) > 2 and sum(1 for m in members if m["role"] == "owner") == 1:
            raise ApiError(E_PROMOTE_FIRST)  # ASSUMED: only blocks groups of 3+

    def delete_pair(self, pid):
        del self.pairs[pid]
        for table in (self.ledger, self.redemptions, self.rewards):
            for key in [k for k, v in table.items() if v["pair"] == pid]:
                del table[key]

    def remove_member(self, uid):
        member = self.members.pop(uid, None)
        if not member:
            return
        pid = member["pair"]
        pair = self.pairs[pid]
        for item in list(self.redemptions.values()):
            if item["pair"] == pid and item["requested_by"] == uid and item["status"] == "requested":
                item.update(status="cancelled", updated=self.stamp())
                self.publish_record("redemptions", "update", item)
        remaining = self.pair_members(pid)
        if not remaining:
            self.delete_pair(pid)
            return
        if len(remaining) == 1:  # ASSUMED: back to pending with a fresh code
            pair["status"] = "pending"
            self.new_invite(pair, remaining[0]["user"])
        elif pair["invite_by"] == uid:
            pair.update(invite_code="", invite_expires="", invite_by="")
        self.publish_member(member, "delete")
        self.publish_pair(pair)

    def gp_members_leave(self, uid, body):
        self.membership(uid)
        self.check_can_leave(uid)
        self.remove_member(uid)

    def gp_account_delete(self, uid, body):
        if body.get("password") != self.users[uid]["password"]:
            raise ApiError(E_PASSWORD)
        self.check_can_leave(uid)
        member = self.members.get(uid)
        self.remove_member(uid)
        # History stays, unlinked from the account (privacy policy).
        if member and member["pair"] in self.pairs:
            for table, fields in ((self.ledger, ("puppy",)),
                                  (self.redemptions, ("puppy", "requested_by"))):
                for item in table.values():
                    for field in fields:
                        if item[field] == uid:
                            item[field] = ""
        del self.users[uid]
        for client in self.clients.values():
            if client.user_id == uid:
                client.user_id = None

    # ----- points and rewards -----

    def add_entry(self, pid, puppy, amount, reason, kind, redemption=""):
        eid = new_id()
        self.ledger[eid] = {"id": eid, "pair": pid, "type": kind, "reason": reason,
                            "amount": amount, "created": self.stamp(), "puppy": puppy,
                            "redemption": redemption}
        self.publish_record("ledger", "create", self.ledger[eid])
        return self.record("ledger", self.ledger[eid])

    def gp_ledger_add(self, uid, body):
        _, pair = self.owner_membership(uid)
        if pair["status"] != "active":
            raise ApiError(E_NOT_ACTIVE)
        target = self.members.get(str(body.get("puppy_id")))
        if not target or target["pair"] != pair["id"] or target["role"] != "puppy":
            raise ApiError(E_INVALID)
        amount = int_field(body, "amount")
        reason = text_field(body, "reason", 200, required=True)
        if amount == 0:
            raise ApiError(E_INVALID)
        if self.balance(pair["id"], target["user"]) + amount < 0:
            raise ApiError(E_BALANCE)  # ASSUMED: balances cannot go negative
        return self.add_entry(pair["id"], target["user"], amount, reason, "manual")

    def own_reward(self, pid, rid):
        reward = self.rewards.get(str(rid))
        if not reward or reward["pair"] != pid:
            raise ApiError(E_UNAVAILABLE)
        return reward

    def gp_rewards_save(self, uid, body):
        _, pair = self.owner_membership(uid)
        fields = {"title": text_field(body, "title", 80, required=True),
                  "description": text_field(body, "description", 300),
                  "cost": int_field(body, "cost"),
                  "active": bool(body.get("active", True))}
        if fields["cost"] < 1:
            raise ApiError(E_INVALID)
        if body.get("id"):
            reward = self.own_reward(pair["id"], body["id"])
            reward.update(fields)
            action = "update"
        else:
            rid = new_id()
            reward = {"id": rid, "pair": pair["id"], **fields, "created": self.stamp()}
            self.rewards[rid] = reward
            action = "create"
        self.publish_record("rewards", action, reward)
        return self.record("rewards", reward)

    def gp_rewards_delete(self, uid, body):
        _, pair = self.owner_membership(uid)
        reward = self.own_reward(pair["id"], body.get("id"))
        del self.rewards[reward["id"]]
        self.publish_record("rewards", "delete", reward)

    def gp_redemptions_request(self, uid, body):
        member, pair = self.membership(uid)
        if member["role"] != "puppy":
            raise ApiError(E_PUPPY_ONLY)
        if pair["status"] != "active":
            raise ApiError(E_NOT_ACTIVE)
        reward = self.own_reward(pair["id"], body.get("reward_id"))
        if not reward["active"]:
            raise ApiError(E_UNAVAILABLE)
        if self.balance(pair["id"], uid) < reward["cost"]:
            raise ApiError(E_FUNDS)  # points are not reserved until approval
        rid, stamp = new_id(), self.stamp()
        self.redemptions[rid] = {
            "id": rid, "pair": pair["id"], "status": "requested", "requested_by": uid,
            "puppy": uid, "reward": reward["id"], "reward_title": reward["title"],
            "cost": reward["cost"], "created": stamp, "updated": stamp}
        self.publish_record("redemptions", "create", self.redemptions[rid])
        return self.record("redemptions", self.redemptions[rid])

    def gp_redemptions_decide(self, uid, body):
        member, pair = self.membership(uid)
        item = self.redemptions.get(str(body.get("id")))
        if not item or item["pair"] != pair["id"]:
            raise ApiError(E_NOT_FOUND, 404)
        action = body.get("action")
        if action not in ("approve", "reject", "cancel"):
            raise ApiError(E_INVALID)
        if action == "cancel":
            if item["requested_by"] != uid:
                raise ApiError(E_FORBIDDEN)
        elif member["role"] != "owner":
            raise ApiError(E_OWNER_ONLY)
        if item["status"] != "requested":
            raise ApiError(E_RESOLVED)
        if action == "approve":
            if pair["status"] != "active":
                raise ApiError(E_NOT_ACTIVE)
            if self.balance(pair["id"], item["puppy"]) < item["cost"]:
                raise ApiError(E_BALANCE)
        item["status"] = {"approve": "approved", "reject": "rejected", "cancel": "cancelled"}[action]
        item["updated"] = self.stamp()
        if action == "approve":
            self.add_entry(pair["id"], item["puppy"], -item["cost"],
                           "Canje: " + item["reward_title"], "redemption", item["id"])
        self.publish_record("redemptions", "update", item)
        return self.record("redemptions", item)


GP_ACTIONS = {
    "pairs/create": Store.gp_pairs_create,
    "pairs/join": Store.gp_pairs_join,
    "pairs/regenerate": Store.gp_pairs_regenerate,
    "pairs/settings": Store.gp_pairs_settings,
    "pairs/status": Store.gp_pairs_status,
    "members/promote": Store.gp_members_promote,
    "members/leave": Store.gp_members_leave,
    "ledger/add": Store.gp_ledger_add,
    "rewards/save": Store.gp_rewards_save,
    "rewards/delete": Store.gp_rewards_delete,
    "redemptions/request": Store.gp_redemptions_request,
    "redemptions/decide": Store.gp_redemptions_decide,
    "account/delete": Store.gp_account_delete,
}

CONTENT_TYPES = {
    ".html": "text/html; charset=utf-8", ".js": "text/javascript; charset=utf-8",
    ".css": "text/css; charset=utf-8", ".json": "application/json",
    ".webmanifest": "application/manifest+json", ".svg": "image/svg+xml",
    ".png": "image/png", ".woff2": "font/woff2", ".ico": "image/x-icon",
}


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    server_version = "gp-mock"
    store = None
    web_root = None
    quiet = False

    def do_GET(self):
        self.dispatch()

    do_HEAD = do_POST = do_PATCH = do_PUT = do_DELETE = do_GET

    def handle(self):
        try:
            super().handle()
        except (BrokenPipeError, ConnectionResetError):
            pass  # clients drop idle keep-alive connections

    def log_message(self, fmt, *args):
        if not self.quiet:
            super().log_message(fmt, *args)

    def read_body(self):
        if "chunked" in self.headers.get("Transfer-Encoding", "").lower():
            chunks, total = [], 0
            while True:
                size = int(self.rfile.readline().split(b";")[0], 16)
                total += size
                if total > 1 << 20:
                    raise ValueError("body too large")
                if size == 0:
                    while self.rfile.readline() not in (b"\r\n", b"\n", b""):
                        pass
                    return b"".join(chunks)
                chunks.append(self.rfile.read(size))
                self.rfile.readline()
        length = int(self.headers.get("Content-Length") or 0)
        if not 0 <= length <= 1 << 20:
            raise ValueError("bad length")
        return self.rfile.read(length)

    def send_bytes(self, status, content_type, payload):
        self.send_response(status)
        if status != 204:
            self.send_header("Content-Type", content_type)
            self.send_header("Content-Length", str(len(payload)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        if self.command != "HEAD" and status != 204:
            self.wfile.write(payload)

    def send_json(self, status, value):
        self.send_bytes(status, "application/json", json.dumps(value).encode())

    def dispatch(self):
        try:
            raw = self.read_body()
        except ValueError:
            self.close_connection = True
            return self.send_json(400, {"status": 400, "message": "Bad request body.", "data": {}})
        url = urlsplit(self.path)
        path = url.path
        try:
            if path == "/api/realtime" and self.command == "GET":
                return self.stream()
            if path.startswith(("/api/", "/_mock/")):
                body = {}
                if raw:
                    try:
                        body = json.loads(raw)
                    except ValueError:
                        body = None
                    if not isinstance(body, dict):
                        raise ApiError("Failed to load the submitted data.")
                # Serialise under the lock; write to the socket outside it.
                with self.store.lock:
                    status, value = self.api(path, parse_qs(url.query), body)
                    payload = b"" if value is None else json.dumps(value).encode()
                return self.send_bytes(status, "application/json", payload)
            if self.web_root and self.command in ("GET", "HEAD"):
                return self.static(path)
            raise ApiError(E_NOT_FOUND, 404)
        except ApiError as e:
            if not self.quiet:
                sys.stderr.write(f"  -> {e.status} {e.message} {e.data or ''}\n")
            self.send_json(e.status, {"status": e.status, "message": e.message, "data": e.data})
        except (BrokenPipeError, ConnectionResetError):
            self.close_connection = True
        except Exception:
            traceback.print_exc()
            self.send_json(500, {"status": 500, "message": "Mock server error.", "data": {}})

    def user_id(self, optional=False):
        """The raw token from Authorization (no "Bearer")."""
        token = self.headers.get("Authorization", "")
        if not token and optional:
            return None
        uid = token_user_id(token)
        if uid not in self.store.users:
            raise ApiError(E_UNAUTHORIZED, 401)
        return uid

    def api(self, path, query, body):
        """Return (status, json value or None)."""
        store, method = self.store, self.command
        if path == "/_mock/reset" and method == "POST":
            store.reset(body.get("scenario", "default"))
            return 200, {"ok": True, "scenario": store.scenario}
        if path == "/api/health":
            return 200, {"code": 200, "message": "API is healthy.", "data": {}}
        if path == "/api/realtime" and method == "POST":
            client = store.clients.get(str(body.get("clientId")))
            if not client:
                raise ApiError("Missing or invalid client id.", 404)
            subs = body.get("subscriptions") or []
            if not isinstance(subs, list) or any(
                    not isinstance(s, str) or "\n" in s or "\r" in s for s in subs):
                raise ApiError(E_INVALID)
            # As in PocketBase, a guest may subscribe but receives nothing.
            client.user_id = self.user_id(optional=True)
            client.subscriptions = subs
            return 204, None

        if path == "/api/collections/users/records" and method == "POST":
            return 200, store.sign_up(body)
        if path == "/api/collections/users/auth-with-password" and method == "POST":
            return 200, store.auth_with_password(body)
        if path == "/api/collections/users/auth-refresh" and method == "POST":
            return 200, store.auth_response(self.user_id())
        match = re.fullmatch(r"/api/collections/users/records/([^/]+)", path)
        if match:
            uid = self.user_id()
            if method == "PATCH":
                return 200, store.update_user(uid, match[1], body)
            if method == "GET" and match[1] == uid:
                return 200, store.user_record(uid)
        match = re.fullmatch(r"/api/collections/(ledger|redemptions|rewards)/records(?:/([^/]+))?",
                             path)
        if match and method == "GET":
            uid = self.user_id()
            if match[2]:
                return 200, store.get_record(uid, match[1], match[2])
            return 200, store.list_records(uid, match[1], query)

        if path == "/api/gp/state" and method == "GET":
            return 200, store.state(self.user_id())
        match = re.fullmatch(r"/api/gp/invite/([^/]*)", path)
        if match and method == "GET":
            return 200, store.invite_info(unquote(match[1]))
        action = GP_ACTIONS.get(path[len("/api/gp/"):]) if path.startswith("/api/gp/") else None
        if action and method == "POST":
            uid = self.user_id()
            return 200, action(store, uid, body) or {"ok": True}
        raise ApiError(E_NOT_FOUND, 404)

    def stream(self):
        client = Client()
        with self.store.lock:
            self.store.clients[client.id] = client
        self.close_connection = True
        try:
            self.send_response(200)
            self.send_header("Content-Type", "text/event-stream")
            self.send_header("Cache-Control", "no-store")
            self.send_header("X-Accel-Buffering", "no")
            self.send_header("Connection", "close")
            self.end_headers()
            hello = json.dumps({"clientId": client.id}, separators=(",", ":"))
            message = f"id:{client.id}\nevent:PB_CONNECT\ndata:{hello}\n\n"
            while message is not None:
                self.wfile.write(message.encode())
                self.wfile.flush()
                try:
                    message = client.queue.get(timeout=15)
                except queue.Empty:
                    message = ": ping\n\n"
        except OSError:
            pass
        finally:
            with self.store.lock:
                self.store.clients.pop(client.id, None)

    def static(self, path):
        relative = unquote(path).lstrip("/")
        target = os.path.realpath(os.path.join(self.web_root, relative))
        inside = target.startswith(self.web_root + os.sep)
        if not (inside and os.path.isfile(target)):
            if relative.startswith("_app/"):
                raise ApiError(E_NOT_FOUND, 404)
            target = os.path.join(self.web_root, "index.html")  # SPA fallback
        with open(target, "rb") as handle:
            payload = handle.read()
        ext = os.path.splitext(target)[1]
        self.send_bytes(200, CONTENT_TYPES.get(ext, "application/octet-stream"), payload)


def main():
    parser = argparse.ArgumentParser(description="Mock GoodPuppy backend.")
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=8090)
    parser.add_argument("--web-root", help="serve a copy of the web client from this directory")
    parser.add_argument("--scenario", default="default", choices=SCENARIOS)
    parser.add_argument("--quiet", action="store_true", help="no request log")
    args = parser.parse_args()

    Handler.store = Store()
    Handler.store.reset(args.scenario)
    Handler.quiet = args.quiet
    if args.web_root:
        Handler.web_root = os.path.realpath(args.web_root)
        if not os.path.isfile(os.path.join(Handler.web_root, "index.html")):
            parser.error("--web-root has no index.html")
    server = ThreadingHTTPServer((args.host, args.port), Handler)
    print(f"GoodPuppy mock on http://{args.host}:{args.port} (scenario: {args.scenario})",
          flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
