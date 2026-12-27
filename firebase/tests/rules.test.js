// Firestore security-rules tests for the co-op features (run in the Firebase emulator).
// Run: npm test   (from C:\CampusLinx\firebase)
const fs = require('fs');
const path = require('path');
const { expect } = require('chai');
const {
  initializeTestEnvironment, assertSucceeds, assertFails,
} = require('@firebase/rules-unit-testing');
const {
  doc, getDoc, setDoc, updateDoc, deleteDoc, collection, getDocs, query, where,
  serverTimestamp, Timestamp, deleteField,
} = require('firebase/firestore');

const PROJECT = 'demo-campuslinx';
let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT,
    firestore: {
      host: '127.0.0.1',
      port: 18087,
      rules: fs.readFileSync(path.join(__dirname, '..', 'firestore.rules'), 'utf8'),
    },
  });
});
after(async () => { await testEnv.cleanup(); });
beforeEach(async () => { await testEnv.clearFirestore(); });

const db = (uid) => testEnv.authenticatedContext(uid).firestore();
const anon = () => testEnv.unauthenticatedContext().firestore();

// Writes that bypass rules (acts like the console / admin SDK).
async function admin(fn) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => { await fn(ctx.firestore()); });
}

// Today's date in India (IST, UTC+5:30), optionally shifted by whole days.
function istDay(offsetDays = 0) {
  const t = Date.now() + (5 * 60 + 30) * 60000 + offsetDays * 86400000;
  return new Date(t).toISOString().slice(0, 10);
}
const DAY = istDay(0);
const WEEK_START = istDay(-3);
const WEEK_END = istDay(3);
const NEXT_WEEK_START = istDay(4);
const NEXT_WEEK_END = istDay(10);
const inMinutes = (m) => Timestamp.fromMillis(Date.now() + m * 60000);

// The instant a week whose last day is istDay(offsetDays) ends: 00:00 IST on the next day.
function istEndOfDay(offsetDays) {
  const nowIst = new Date(Date.now() + (5 * 60 + 30) * 60000);
  const utcMidnightAfter = Date.UTC(nowIst.getUTCFullYear(), nowIst.getUTCMonth(), nowIst.getUTCDate() + offsetDays + 1);
  return Timestamp.fromMillis(utcMidnightAfter - (5 * 60 + 30) * 60000);
}
const WEEK_ENDS_AT = istEndOfDay(3); // the current week ends istDay(3) + 1, 00:00 IST

const players1 = (uid, nick = 'Alice', colour = 0) => ({ [uid]: { nick, colour } });

function partyDoc(creator, players, extra = {}) {
  return {
    creator, players, weekStart: WEEK_START, weekEnd: WEEK_END, weekEndsAt: WEEK_ENDS_AT, skin: 0,
    createdAt: serverTimestamp(), ...extra,
  };
}

async function seedParty(id, creator, players, extra = {}) {
  await admin((d) => setDoc(doc(d, 'parties', id), {
    creator, players, weekStart: WEEK_START, weekEnd: WEEK_END, weekEndsAt: WEEK_ENDS_AT, skin: 0,
    createdAt: Timestamp.now(), ...extra,
  }));
}

// A party whose week ended a few days ago (as it would look the following week).
function endedWeek(extra = {}) {
  return { weekStart: istDay(-10), weekEnd: istDay(-4), weekEndsAt: istEndOfDay(-4), ...extra };
}

async function seedOldSession(uid, n, day = DAY, partyId = 'p1') {
  await admin((d) => setDoc(doc(d, 'sessions', `${uid}_${day}_${n}`), {
    uid, day, n, partyId, startedAt: Timestamp.fromMillis(Date.now() - 30 * 60000),
  }));
}

function hitDoc(uid, day, n, slot, partyId = 'p1') {
  return { uid, day, n, slot, at: serverTimestamp(), partyId };
}

function sessionDoc(uid, day, n, partyId = 'p1') {
  return { uid, day, n, partyId, startedAt: serverTimestamp() };
}

// =====================================================================================
describe('friend codes', () => {
  beforeEach(async () => {
    await admin((d) => setDoc(doc(d, 'codes', 'ABCD2345'), {
      uid: 'alice', nick: 'Alice', colour: 2, at: Timestamp.now(),
    }));
  });

  it('signed-in user can read one exact code and gets only nickname + colour', async () => {
    const s = await assertSucceeds(getDoc(doc(db('bob'), 'codes', 'ABCD2345')));
    expect(s.data().nick).to.equal('Alice');
    expect(s.data().colour).to.equal(2);
    expect(Object.keys(s.data()).sort()).to.deep.equal(['at', 'colour', 'nick', 'uid']);
  });

  it('signed-out user cannot read a code', async () => {
    await assertFails(getDoc(doc(anon(), 'codes', 'ABCD2345')));
  });

  it('listing codes is denied', async () => {
    await assertFails(getDocs(collection(db('bob'), 'codes')));
  });

  it('a user can create their own code, not someone else\'s', async () => {
    await assertSucceeds(setDoc(doc(db('bob'), 'codes', 'BOB23456'), {
      uid: 'bob', nick: 'Bob', colour: 1, at: serverTimestamp(),
    }));
    await assertFails(setDoc(doc(db('bob'), 'codes', 'EVIL2345'), {
      uid: 'alice', nick: 'Bob', colour: 1, at: serverTimestamp(),
    }));
  });

  it('rejects bad codes, nicknames and colours', async () => {
    await assertFails(setDoc(doc(db('bob'), 'codes', 'abcd2345'), {
      uid: 'bob', nick: 'Bob', colour: 1, at: serverTimestamp(),
    })); // lowercase / wrong length rules
    await assertFails(setDoc(doc(db('bob'), 'codes', 'BOB23456'), {
      uid: 'bob', nick: 'Bob', colour: 5, at: serverTimestamp(),
    }));
    await assertFails(setDoc(doc(db('bob'), 'codes', 'BOB23456'), {
      uid: 'bob', nick: '', colour: 1, at: serverTimestamp(),
    }));
  });

  it('nobody else can change or delete my code', async () => {
    await assertFails(updateDoc(doc(db('bob'), 'codes', 'ABCD2345'), { nick: 'Hacked' }));
    await assertFails(deleteDoc(doc(db('bob'), 'codes', 'ABCD2345')));
  });

  it('regenerating deletes the old code so it can no longer be read', async () => {
    await assertSucceeds(setDoc(doc(db('alice'), 'codes', 'ALICE234'), {
      uid: 'alice', nick: 'Alice', colour: 2, at: serverTimestamp(),
    }));
    await assertSucceeds(deleteDoc(doc(db('alice'), 'codes', 'ABCD2345')));
    const old = await assertSucceeds(getDoc(doc(db('bob'), 'codes', 'ABCD2345')));
    expect(old.exists()).to.equal(false);
  });
});

// =====================================================================================
describe('friend requests and friendships', () => {
  const FID = 'alice_bob';
  const request = (from, to, fromNick, fromColour) => ({
    members: [from, to], from, accepted: false, fromNick, fromColour, createdAt: serverTimestamp(),
  });

  async function seedRequest() {
    await admin((d) => setDoc(doc(d, 'friendships', FID), {
      members: ['alice', 'bob'], from: 'alice', accepted: false, fromNick: 'Alice',
      fromColour: 0, createdAt: Timestamp.now(),
    }));
  }

  it('a user can send a request to another user (accepted = false)', async () => {
    await assertSucceeds(setDoc(doc(db('alice'), 'friendships', FID), request('alice', 'bob', 'Alice', 0)));
  });

  it('a request cannot be created already accepted, or with another sender, or to self', async () => {
    await assertFails(setDoc(doc(db('alice'), 'friendships', FID), { ...request('alice', 'bob', 'Alice', 0), accepted: true }));
    await assertFails(setDoc(doc(db('alice'), 'friendships', FID), request('bob', 'alice', 'Alice', 0)));
    await assertFails(setDoc(doc(db('alice'), 'friendships', 'alice_alice'), {
      members: ['alice', 'alice'], from: 'alice', accepted: false, fromNick: 'Alice', fromColour: 0, createdAt: serverTimestamp(),
    }));
  });

  it('a request cannot carry the other person\'s profile', async () => {
    await assertFails(setDoc(doc(db('alice'), 'friendships', FID), {
      ...request('alice', 'bob', 'Alice', 0), toNick: 'Bob', toColour: 1,
    }));
    await assertFails(setDoc(doc(db('alice'), 'friendships', FID), {
      ...request('alice', 'bob', 'Alice', 0), toNick: 'Bob', toColour: 1, acceptedAt: serverTimestamp(),
    }));
  });

  it('sender and target can read the request; an outsider cannot (get or list)', async () => {
    await seedRequest();
    await assertSucceeds(getDoc(doc(db('alice'), 'friendships', FID)));
    await assertSucceeds(getDoc(doc(db('bob'), 'friendships', FID)));
    await assertFails(getDoc(doc(db('carol'), 'friendships', FID)));
    // carol may only query docs that contain her own uid (which returns nothing) ...
    const carolList = await assertSucceeds(getDocs(query(collection(db('carol'), 'friendships'), where('members', 'array-contains', 'carol'))));
    expect(carolList.size).to.equal(0);
    // ... she cannot list the collection or query other people's pairs
    await assertFails(getDocs(collection(db('carol'), 'friendships')));
    await assertFails(getDocs(query(collection(db('carol'), 'friendships'), where('members', 'array-contains', 'bob'))));
  });

  it('the target lists incoming requests with members array-contains', async () => {
    await seedRequest();
    const snap = await assertSucceeds(getDocs(query(collection(db('bob'), 'friendships'), where('members', 'array-contains', 'bob'))));
    expect(snap.size).to.equal(1);
    expect(snap.docs[0].data().from).to.equal('alice');
  });

  it('only the other person can accept, and only by flipping accepted + adding their profile', async () => {
    await seedRequest();
    // sender cannot accept their own request
    await assertFails(updateDoc(doc(db('alice'), 'friendships', FID), {
      accepted: true, toNick: 'Bob', toColour: 1, acceptedAt: serverTimestamp(),
    }));
    // outsider cannot accept
    await assertFails(updateDoc(doc(db('carol'), 'friendships', FID), {
      accepted: true, toNick: 'Carol', toColour: 2, acceptedAt: serverTimestamp(),
    }));
    // target accepts
    await assertSucceeds(updateDoc(doc(db('bob'), 'friendships', FID), {
      accepted: true, toNick: 'Bob', toColour: 1, acceptedAt: serverTimestamp(),
    }));
    const s = await assertSucceeds(getDoc(doc(db('alice'), 'friendships', FID)));
    expect(s.data().accepted).to.equal(true);
    expect(s.data().toNick).to.equal('Bob');
    // accepted request cannot be rewritten afterwards
    await assertFails(updateDoc(doc(db('bob'), 'friendships', FID), { accepted: false }));
    await assertFails(updateDoc(doc(db('bob'), 'friendships', FID), { fromNick: 'Mallory' }));
    // ... not even by "accepting" it a second time with a new nickname / colour
    await assertFails(updateDoc(doc(db('bob'), 'friendships', FID), {
      accepted: true, toNick: 'Mallory', toColour: 3, acceptedAt: serverTimestamp(),
    }));
    await assertFails(updateDoc(doc(db('bob'), 'friendships', FID), { toNick: 'Mallory' }));
    await assertFails(updateDoc(doc(db('alice'), 'friendships', FID), {
      accepted: true, toNick: 'Alice2', toColour: 0, acceptedAt: serverTimestamp(),
    }));
    const after = await assertSucceeds(getDoc(doc(db('alice'), 'friendships', FID)));
    expect(after.data().toNick).to.equal('Bob');
    expect(after.data().accepted).to.equal(true);
  });

  it('accepting with a bad colour is rejected', async () => {
    await seedRequest();
    await assertFails(updateDoc(doc(db('bob'), 'friendships', FID), {
      accepted: true, toNick: 'Bob', toColour: 9, acceptedAt: serverTimestamp(),
    }));
  });

  it('either member can remove the friend; outsiders cannot', async () => {
    await seedRequest();
    await assertFails(deleteDoc(doc(db('carol'), 'friendships', FID)));
    await assertSucceeds(deleteDoc(doc(db('bob'), 'friendships', FID)));
  });

  it('blocked people cannot send a request again and cannot be accepted', async () => {
    await seedRequest();
    await assertSucceeds(setDoc(doc(db('bob'), 'blocks', 'bob', 'list', 'alice'), { at: serverTimestamp() }));
    // alice tries to send a new request after bob blocked her
    await assertFails(setDoc(doc(db('alice'), 'friendships', 'alice_bob_2'), request('alice', 'bob', 'Alice', 0)));
    // bob blocked alice: bob does not accept the pending request
    await assertFails(updateDoc(doc(db('bob'), 'friendships', FID), {
      accepted: true, toNick: 'Bob', toColour: 1, acceptedAt: serverTimestamp(),
    }));
  });

  it('block lists are private', async () => {
    await assertSucceeds(setDoc(doc(db('bob'), 'blocks', 'bob', 'list', 'alice'), { at: serverTimestamp() }));
    await assertSucceeds(getDoc(doc(db('bob'), 'blocks', 'bob', 'list', 'alice')));
    await assertSucceeds(setDoc(doc(db('alice'), 'blocks', 'alice', 'list', 'bob'), { at: serverTimestamp() }));
    await assertFails(getDoc(doc(db('alice'), 'blocks', 'bob', 'list', 'alice')));
    await assertFails(getDocs(collection(db('alice'), 'blocks', 'bob', 'list')));
    await assertFails(setDoc(doc(db('carol'), 'blocks', 'alice', 'list', 'bob'), { at: serverTimestamp() }));
  });
});

// =====================================================================================
describe('parties and invites', () => {
  const P1 = 'p1';
  const P5 = { alice: { nick: 'Alice', colour: 0 }, bob: { nick: 'Bob', colour: 1 }, carol: { nick: 'Carol', colour: 2 }, dave: { nick: 'Dave', colour: 3 }, erin: { nick: 'Erin', colour: 4 } };
  const P4 = { alice: { nick: 'Alice', colour: 0 }, bob: { nick: 'Bob', colour: 1 }, carol: { nick: 'Carol', colour: 2 }, dave: { nick: 'Dave', colour: 3 } };

  it('a user can create a party alone, with only nickname + colour', async () => {
    await assertSucceeds(setDoc(doc(db('alice'), 'parties', P1), partyDoc('alice', players1('alice'))));
  });

  it('party creation is validated', async () => {
    // cannot create a party already containing someone else
    await assertFails(setDoc(doc(db('alice'), 'parties', P1), partyDoc('alice', { alice: { nick: 'Alice', colour: 0 }, bob: { nick: 'Bob', colour: 1 } })));
    // creator must be me
    await assertFails(setDoc(doc(db('alice'), 'parties', P1), partyDoc('bob', players1('alice'))));
    // colour slot 0..4 only
    await assertFails(setDoc(doc(db('alice'), 'parties', P1), partyDoc('alice', { alice: { nick: 'Alice', colour: 5 } })));
    // no extra fields (e.g. no portal id, no password, no attendance)
    await assertFails(setDoc(doc(db('alice'), 'parties', P1), partyDoc('alice', players1('alice'), { portalId: '123' })));
    // no invite at creation
    await assertFails(setDoc(doc(db('alice'), 'parties', P1), partyDoc('alice', players1('alice'), { invite: { code: 'ABCD2345', expiresAt: inMinutes(5) } })));
    // weekEndsAt (the server-checked end of the week) is required and must be within the next week
    const noEnd = partyDoc('alice', players1('alice'));
    delete noEnd.weekEndsAt;
    await assertFails(setDoc(doc(db('alice'), 'parties', P1), noEnd));
    await assertFails(setDoc(doc(db('alice'), 'parties', P1), partyDoc('alice', players1('alice'), { weekEndsAt: Timestamp.fromMillis(Date.now() - 60000) })));
    await assertFails(setDoc(doc(db('alice'), 'parties', P1), partyDoc('alice', players1('alice'), { weekEndsAt: inMinutes(8 * 24 * 60) })));
    await assertFails(setDoc(doc(db('alice'), 'parties', P1), partyDoc('alice', players1('alice'), { weekEndsAt: 'tomorrow' })));
  });

  it('only members can read a party', async () => {
    await seedParty(P1, 'alice', players1('alice'));
    await assertSucceeds(getDoc(doc(db('alice'), 'parties', P1)));
    await assertFails(getDoc(doc(db('bob'), 'parties', P1)));
    await assertFails(getDocs(query(collection(db('bob'), 'parties'), where('creator', '==', 'alice'))));
  });

  describe('with an invite', () => {
    let seededInviteExp;
    beforeEach(async () => {
      seededInviteExp = inMinutes(9);
      await seedParty(P1, 'alice', players1('alice'));
      await admin((d) => setDoc(doc(d, 'invites', 'ABCD2345'), { partyId: P1, createdAt: Timestamp.now(), expiresAt: seededInviteExp }));
      await admin((d) => updateDoc(doc(d, 'parties', P1), { invite: { code: 'ABCD2345', expiresAt: seededInviteExp } }));
    });

    it('the creator makes an invite up to 10 minutes long', async () => {
      await assertSucceeds(setDoc(doc(db('alice'), 'invites', 'WXYZ2345'), {
        partyId: P1, createdAt: serverTimestamp(), expiresAt: inMinutes(10),
      }));
      // longer than 10 minutes is rejected
      await assertFails(setDoc(doc(db('alice'), 'invites', 'LONG2345'), {
        partyId: P1, createdAt: serverTimestamp(), expiresAt: inMinutes(11),
      }));
      // already expired is rejected
      await assertFails(setDoc(doc(db('alice'), 'invites', 'OLD23456'), {
        partyId: P1, createdAt: serverTimestamp(), expiresAt: inMinutes(-1),
      }));
      // non-members cannot create invites
      await assertFails(setDoc(doc(db('bob'), 'invites', 'BOB23456'), {
        partyId: P1, createdAt: serverTimestamp(), expiresAt: inMinutes(5),
      }));
      // signed out
      await assertFails(setDoc(doc(anon(), 'invites', 'ANON2345'), {
        partyId: P1, createdAt: serverTimestamp(), expiresAt: inMinutes(5),
      }));
      // an ordinary member (not the creator) cannot make an invite either
      await admin((d) => updateDoc(doc(d, 'parties', P1), { 'players.bob': { nick: 'Bob', colour: 1 } }));
      await assertFails(setDoc(doc(db('bob'), 'invites', 'BOBM2345'), {
        partyId: P1, createdAt: serverTimestamp(), expiresAt: inMinutes(5),
      }));
    });

    it('an invite can be read one at a time but not listed', async () => {
      await assertSucceeds(getDoc(doc(db('bob'), 'invites', 'ABCD2345')));
      await assertFails(getDocs(collection(db('bob'), 'invites')));
    });

    it('party.invite must point at a real invite for this party with matching expiresAt within 10 minutes', async () => {
      const freshExp = inMinutes(8);
      await admin((d) => setDoc(doc(d, 'invites', 'FRSH2345'), { partyId: P1, createdAt: Timestamp.now(), expiresAt: freshExp }));
      await assertSucceeds(updateDoc(doc(db('alice'), 'parties', P1), { invite: { code: 'FRSH2345', expiresAt: freshExp } }));
      await assertFails(updateDoc(doc(db('alice'), 'parties', P1), { invite: { code: 'ABCD2345', expiresAt: inMinutes(10) } }));
      await assertFails(updateDoc(doc(db('alice'), 'parties', P1), { invite: { code: 'NOPE2345', expiresAt: seededInviteExp } }));
      await assertFails(updateDoc(doc(db('alice'), 'parties', P1), { invite: { code: 'ABCD2345', expiresAt: inMinutes(11) } }));
      // a non-member cannot change the invite
      await assertFails(updateDoc(doc(db('bob'), 'parties', P1), { invite: { code: 'FRSH2345', expiresAt: freshExp } }));
    });

    it('a user with a valid invite joins as the next player with only nickname + colour', async () => {
      await assertSucceeds(updateDoc(doc(db('bob'), 'parties', P1), { 'players.bob': { nick: 'Bob', colour: 1 } }));
      const s = await assertSucceeds(getDoc(doc(db('bob'), 'parties', P1)));
      expect(Object.keys(s.data().players).sort()).to.deep.equal(['alice', 'bob']);
    });

    it('joining cannot smuggle extra fields or add someone else', async () => {
      await assertFails(updateDoc(doc(db('bob'), 'parties', P1), { 'players.bob': { nick: 'Bob', colour: 1, uid: 'x' } }));
      await assertFails(updateDoc(doc(db('bob'), 'parties', P1), { 'players.bob': { nick: 'Bob', colour: 1 }, 'players.carol': { nick: 'Carol', colour: 2 } }));
      await assertFails(updateDoc(doc(db('bob'), 'parties', P1), { 'players.bob': { nick: 'Bob', colour: 7 } }));
      await assertFails(updateDoc(doc(db('bob'), 'parties', P1), { 'players.bob': { nick: 'Bob', colour: 1 }, skin: 3 }));
    });

    it('nobody can join without an invite on the party', async () => {
      await seedParty('p2', 'alice', players1('alice'));
      await assertFails(updateDoc(doc(db('bob'), 'parties', 'p2'), { 'players.bob': { nick: 'Bob', colour: 1 } }));
    });

    it('an expired invite cannot be read or used to join', async () => {
      await admin((d) => setDoc(doc(d, 'invites', 'EXPD2345'), { partyId: P1, createdAt: Timestamp.now(), expiresAt: Timestamp.fromMillis(Date.now() - 1000) }));
      await admin((d) => updateDoc(doc(d, 'parties', P1), { invite: { code: 'EXPD2345', expiresAt: Timestamp.fromMillis(Date.now() - 1000) } }));
      await assertFails(getDoc(doc(db('bob'), 'invites', 'EXPD2345')));
      await assertFails(updateDoc(doc(db('bob'), 'parties', P1), { 'players.bob': { nick: 'Bob', colour: 1 } }));
    });

    it('an invite that is not referenced by the party cannot be used', async () => {
      // fresh invite doc beyond the party's current invite code
      await admin((d) => updateDoc(doc(d, 'parties', P1), { invite: { code: 'EXPD2345', expiresAt: inMinutes(5) } }));
      await assertFails(updateDoc(doc(db('bob'), 'parties', P1), { 'players.bob': { nick: 'Bob', colour: 1 } }));
    });

    it('the 5-member limit is enforced (6th person is rejected)', async () => {
      await seedParty('full', 'alice', P5);
      await admin((d) => setDoc(doc(d, 'invites', 'FULL2345'), { partyId: 'full', createdAt: Timestamp.now(), expiresAt: inMinutes(9) }));
      await admin((d) => updateDoc(doc(d, 'parties', 'full'), { invite: { code: 'FULL2345', expiresAt: inMinutes(9) } }));
      await assertFails(updateDoc(doc(db('frank'), 'parties', 'full'), { 'players.frank': { nick: 'Frank', colour: 0 } }));
      // while a 5th member still fits
      await assertSucceeds(updateDoc(doc(db('erin'), 'parties', P1), { 'players.erin': { nick: 'Erin', colour: 4 } }));
    });
  });

  describe('leaving, removing, week rollover, deleting', () => {
    beforeEach(async () => {
      await seedParty(P1, 'alice', P4);
    });

    it('a member can leave on their own', async () => {
      await assertSucceeds(updateDoc(doc(db('bob'), 'parties', P1), { 'players.bob': deleteField() }));
      // a member cannot remove someone else
      await seedParty('p3', 'alice', P4);
      await assertFails(updateDoc(doc(db('bob'), 'parties', 'p3'), { 'players.carol': deleteField() }));
    });

    it('the creator can remove a member, but not kick everyone and cannot walk out', async () => {
      await assertFails(updateDoc(doc(db('alice'), 'parties', P1), { 'players.alice': deleteField() }));
      await assertSucceeds(updateDoc(doc(db('alice'), 'parties', P1), { 'players.bob': deleteField() }));
      await seedParty('p3', 'alice', P4);
      await assertFails(updateDoc(doc(db('alice'), 'parties', 'p3'), { 'players.bob': deleteField(), 'players.carol': deleteField() }));
    });

    it('MID-WEEK ROLLOVER: a member cannot move a running week (the boss reset is rejected)', async () => {
      // party p1 is in its current week (weekEndsAt = WEEK_ENDS_AT, still in the future)
      const nextWeek = { weekStart: NEXT_WEEK_START, weekEnd: NEXT_WEEK_END, weekEndsAt: istEndOfDay(10) };
      await assertFails(updateDoc(doc(db('bob'), 'parties', P1), nextWeek));
      await assertFails(updateDoc(doc(db('alice'), 'parties', P1), nextWeek));
      // pretending the week ends right now (no weekEndsAt change is allowed either)
      const fakeEnd = { weekStart: NEXT_WEEK_START, weekEnd: NEXT_WEEK_END, weekEndsAt: inMinutes(1) };
      await assertFails(updateDoc(doc(db('bob'), 'parties', P1), fakeEnd));
      // old fields only (no weekEndsAt) is rejected too
      await assertFails(updateDoc(doc(db('bob'), 'parties', P1), { weekStart: NEXT_WEEK_START, weekEnd: NEXT_WEEK_END }));
      const p = await assertSucceeds(getDoc(doc(db('alice'), 'parties', P1)));
      expect(p.data().weekStart).to.equal(WEEK_START);
    });

    it('week rollover: only after the old week ended, only forward, only one week at a time', async () => {
      // a party whose week ended a few days ago, seeded like it was created last week
      await seedParty('old', 'alice', P4, endedWeek());
      // an outsider cannot roll it over
      await assertFails(updateDoc(doc(db('frank'), 'parties', 'old'), { weekStart: WEEK_START, weekEnd: WEEK_END, weekEndsAt: WEEK_ENDS_AT }));
      // a member starts the current week
      await assertSucceeds(updateDoc(doc(db('bob'), 'parties', 'old'), { weekStart: WEEK_START, weekEnd: WEEK_END, weekEndsAt: WEEK_ENDS_AT }));
      const p = await assertSucceeds(getDoc(doc(db('alice'), 'parties', 'old')));
      expect(p.data().weekStart).to.equal(WEEK_START);
      // moving back to the old week is rejected
      await assertFails(updateDoc(doc(db('bob'), 'parties', 'old'), { weekStart: istDay(-10), weekEnd: istDay(-4), weekEndsAt: istEndOfDay(-4) }));
      // rolling again right away (the new week is still running) is rejected ...
      await assertFails(updateDoc(doc(db('alice'), 'parties', 'old'), { weekStart: NEXT_WEEK_START, weekEnd: NEXT_WEEK_END, weekEndsAt: istEndOfDay(10) }));
      // ... and so is jumping two weeks ahead in one go
      await seedParty('older', 'alice', P4, { weekStart: istDay(-24), weekEnd: istDay(-18), weekEndsAt: istEndOfDay(-18) });
      await assertFails(updateDoc(doc(db('bob'), 'parties', 'older'), { weekStart: istDay(4), weekEnd: istDay(10), weekEndsAt: istEndOfDay(10) }));
      // a rollover cannot smuggle other fields
      await seedParty('old2', 'alice', P4, endedWeek());
      await assertFails(updateDoc(doc(db('carol'), 'parties', 'old2'), { weekStart: WEEK_START, weekEnd: WEEK_END, weekEndsAt: WEEK_ENDS_AT, creator: 'carol' }));
      // missing / bad / too-far weekEndsAt is rejected
      await assertFails(updateDoc(doc(db('bob'), 'parties', 'old2'), { weekStart: WEEK_START, weekEnd: WEEK_END }));
      await assertFails(updateDoc(doc(db('bob'), 'parties', 'old2'), { weekStart: WEEK_START, weekEnd: WEEK_END, weekEndsAt: inMinutes(-5) }));
      await assertFails(updateDoc(doc(db('bob'), 'parties', 'old2'), { weekStart: WEEK_START, weekEnd: WEEK_END, weekEndsAt: inMinutes(8 * 24 * 60) }));
      // the new week may not overlap the old one
      await assertFails(updateDoc(doc(db('bob'), 'parties', 'old2'), { weekStart: istDay(-4), weekEnd: istDay(2), weekEndsAt: WEEK_ENDS_AT }));
    });

    it('players cannot be edited in place or colours changed', async () => {
      await assertFails(updateDoc(doc(db('bob'), 'parties', P1), { 'players.alice.nick': 'Hacked' }));
      await assertFails(updateDoc(doc(db('bob'), 'parties', P1), { 'players.bob.colour': 0 }));
      await assertFails(updateDoc(doc(db('bob'), 'parties', P1), { creator: 'bob' }));
    });

    it('only the creator (or a lone member) can delete the party', async () => {
      await assertFails(deleteDoc(doc(db('carol'), 'parties', P1)));
      await assertFails(deleteDoc(doc(db('bob'), 'parties', P1)));
      await seedParty('solo', 'alice', players1('alice'));
      await assertSucceeds(deleteDoc(doc(db('alice'), 'parties', 'solo')));
      await assertSucceeds(deleteDoc(doc(db('alice'), 'parties', P1)));
    });
  });
});

// =====================================================================================
describe('weekly raid hits and focus sessions', () => {
  const P1 = 'p1';
  const players2 = { alice: { nick: 'Alice', colour: 0 }, bob: { nick: 'Bob', colour: 1 } };

  beforeEach(async () => {
    await seedParty(P1, 'alice', players2);
  });

  it('tapping Start creates a session with a server timestamp, id = uid_day_n', async () => {
    await assertSucceeds(setDoc(doc(db('alice'), 'sessions', `alice_${DAY}_0`), sessionDoc('alice', DAY, 0)));
    // a phone-supplied timestamp is rejected
    await admin((d) => deleteDoc(doc(d, 'sessions', `alice_${DAY}_0`)));
    await assertFails(setDoc(doc(db('alice'), 'sessions', `alice_${DAY}_0`), { ...sessionDoc('alice', DAY, 0), startedAt: Timestamp.now() }));
    // wrong id, someone else's uid, or a day outside the party week are rejected
    await assertFails(setDoc(doc(db('alice'), 'sessions', `alice_${DAY}_1`), sessionDoc('alice', DAY, 0)));
    await assertFails(setDoc(doc(db('alice'), 'sessions', `bob_${DAY}_0`), sessionDoc('alice', DAY, 0)));
    await assertFails(setDoc(doc(db('alice'), 'sessions', `alice_${istDay(-20)}_0`), sessionDoc('alice', istDay(-20), 0)));
    // non-members cannot start a session
    await assertFails(setDoc(doc(db('carol'), 'sessions', `carol_${DAY}_0`), sessionDoc('carol', DAY, 0)));
  });

  it('EARLY HIT: the hit is rejected right after Start (25 minutes not over)', async () => {
    await assertSucceeds(setDoc(doc(db('alice'), 'sessions', `alice_${DAY}_0`), sessionDoc('alice', DAY, 0)));
    await assertFails(setDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${DAY}_0`), hitDoc('alice', DAY, 0, 0)));
  });

  it('a hit without any session is rejected', async () => {
    await assertFails(setDoc(doc(db('bob'), 'parties', P1, 'hits', `bob_${DAY}_0`), hitDoc('bob', DAY, 0, 1)));
  });

  it('a hit with the matching session 25+ minutes old is accepted', async () => {
    await seedOldSession('alice', 0);
    await assertSucceeds(setDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${DAY}_0`), hitDoc('alice', DAY, 0, 0)));
  });

  it('DUPLICATE HIT: the same uid_date_number cannot be written twice', async () => {
    await seedOldSession('alice', 0);
    await assertSucceeds(setDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${DAY}_0`), hitDoc('alice', DAY, 0, 0)));
    await assertFails(setDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${DAY}_0`), hitDoc('alice', DAY, 0, 0)));
    await assertFails(setDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${DAY}_0`), hitDoc('alice', DAY, 0, 0, P1)));
  });

  it('hits cannot be edited or deleted, not even by their owner', async () => {
    await seedOldSession('alice', 0);
    await assertSucceeds(setDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${DAY}_0`), hitDoc('alice', DAY, 0, 0)));
    await assertFails(updateDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${DAY}_0`), { n: 1 }));
    await assertFails(deleteDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${DAY}_0`)));
    // the session behind a landed hit cannot be deleted either
    await seedOldSession('bob', 0);
    await assertSucceeds(setDoc(doc(db('bob'), 'parties', P1, 'hits', `bob_${DAY}_0`), hitDoc('bob', DAY, 0, 1)));
    await admin((d) => setDoc(doc(d, 'sessions', `bob_${DAY}_0`), {
      uid: 'bob', day: DAY, n: 0, partyId: P1, startedAt: Timestamp.fromMillis(Date.now() - 30 * 60000),
    }));
    await assertFails(deleteDoc(doc(db('bob'), 'sessions', `bob_${DAY}_0`)));
  });

  it('an unused session can be cancelled by its owner only', async () => {
    await assertSucceeds(setDoc(doc(db('alice'), 'sessions', `alice_${DAY}_0`), sessionDoc('alice', DAY, 0)));
    await assertFails(deleteDoc(doc(db('bob'), 'sessions', `alice_${DAY}_0`)));
    await assertSucceeds(deleteDoc(doc(db('alice'), 'sessions', `alice_${DAY}_0`)));
  });

  it('the id must match uid_day_n and n must count up 0,1,2,3 (max 4 per day)', async () => {
    await seedOldSession('alice', 0);
    // id says _1 but the document says n = 0
    await assertFails(setDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${DAY}_1`), hitDoc('alice', DAY, 0, 0)));
    // n = 1 without hit 0
    await seedOldSession('alice', 1);
    await assertFails(setDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${DAY}_1`), hitDoc('alice', DAY, 1, 0)));
    // n = 4 does not exist
    await assertFails(setDoc(doc(db('alice'), 'sessions', `alice_${DAY}_4`), sessionDoc('alice', DAY, 4)));
    await assertFails(setDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${DAY}_4`), hitDoc('alice', DAY, 4, 0)));
  });

  it('four hits in one day are allowed, in order, and nothing more', async () => {
    for (let n = 0; n < 4; n++) {
      await seedOldSession('alice', n);
      await assertSucceeds(setDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${DAY}_${n}`), hitDoc('alice', DAY, n, 0)));
    }
    await assertFails(setDoc(doc(db('alice'), 'sessions', `alice_${DAY}_4`), sessionDoc('alice', DAY, 4)));
  });

  it('hit fields are validated (own uid, own colour slot, server time, party week)', async () => {
    await seedOldSession('alice', 0);
    // someone else's uid
    await assertFails(setDoc(doc(db('alice'), 'parties', P1, 'hits', `bob_${DAY}_0`), hitDoc('bob', DAY, 0, 1)));
    // wrong colour slot (alice is 0, not 1)
    await assertFails(setDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${DAY}_0`), hitDoc('alice', DAY, 0, 1)));
    // phone-supplied timestamp
    await assertFails(setDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${DAY}_0`), { ...hitDoc('alice', DAY, 0, 0), at: Timestamp.now() }));
    // extra fields
    await assertFails(setDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${DAY}_0`), { ...hitDoc('alice', DAY, 0, 0), note: 'x' }));
    // day outside the party's week
    await seedOldSession('alice', 0, istDay(-20));
    await assertFails(setDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${istDay(-20)}_0`), hitDoc('alice', istDay(-20), 0, 0)));
    // hit written under another party than the session's party
    await seedParty('p2', 'alice', players2);
    await assertFails(setDoc(doc(db('alice'), 'parties', 'p2', 'hits', `alice_${DAY}_0`), hitDoc('alice', DAY, 0, 0, 'p2')));
    // non-member
    await admin((d) => setDoc(doc(d, 'sessions', `carol_${DAY}_0`), {
      uid: 'carol', day: DAY, n: 0, partyId: P1, startedAt: Timestamp.fromMillis(Date.now() - 30 * 60000),
    }));
    await assertFails(setDoc(doc(db('carol'), 'parties', P1, 'hits', `carol_${DAY}_0`), hitDoc('carol', DAY, 0, 2)));
  });

  it('party members can read the hits, outsiders cannot', async () => {
    await seedOldSession('alice', 0);
    await assertSucceeds(setDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${DAY}_0`), hitDoc('alice', DAY, 0, 0)));
    await assertSucceeds(getDoc(doc(db('bob'), 'parties', P1, 'hits', `alice_${DAY}_0`)));
    const snap = await assertSucceeds(getDocs(collection(db('bob'), 'parties', P1, 'hits')));
    expect(snap.size).to.equal(1);
    await assertFails(getDoc(doc(db('carol'), 'parties', P1, 'hits', `alice_${DAY}_0`)));
    await assertFails(getDocs(collection(db('carol'), 'parties', P1, 'hits')));
  });

  it('sessions are private to their owner and cannot be listed', async () => {
    await assertSucceeds(setDoc(doc(db('alice'), 'sessions', `alice_${DAY}_0`), sessionDoc('alice', DAY, 0)));
    await assertSucceeds(getDoc(doc(db('alice'), 'sessions', `alice_${DAY}_0`)));
    await assertFails(getDoc(doc(db('bob'), 'sessions', `alice_${DAY}_0`)));
    await assertFails(getDocs(collection(db('alice'), 'sessions')));
  });

  it('a session cannot be edited', async () => {
    await assertSucceeds(setDoc(doc(db('alice'), 'sessions', `alice_${DAY}_0`), sessionDoc('alice', DAY, 0)));
    await assertFails(updateDoc(doc(db('alice'), 'sessions', `alice_${DAY}_0`), { startedAt: Timestamp.fromMillis(Date.now() - 3600000) }));
  });
});

// =====================================================================================
describe('everything else is closed', () => {
  it('unknown collections cannot be read or written', async () => {
    await assertFails(setDoc(doc(db('alice'), 'users', 'alice'), { portalId: 'x' }));
    await assertFails(getDoc(doc(db('alice'), 'users', 'alice')));
    await assertFails(setDoc(doc(db('alice'), 'portalSessions', 'alice'), { cookie: 'x' }));
    await assertFails(setDoc(doc(anon(), 'codes', 'ANON2345'), { uid: 'anon', nick: 'A', colour: 0, at: serverTimestamp() }));
  });
});

// =====================================================================================
describe('hardening regression checks', () => {
  const P1 = 'p1';

  it('rejects whitespace-only and control-character nicknames', async () => {
    await assertFails(setDoc(doc(db('alice'), 'codes', 'NICK2345'), {
      uid: 'alice', nick: '   ', colour: 0, at: serverTimestamp(),
    }));
    await assertFails(setDoc(doc(db('alice'), 'codes', 'NICK2346'), {
      uid: 'alice', nick: 'Alice\n', colour: 0, at: serverTimestamp(),
    }));
  });

  it('rejects oversized block docs and self-blocks', async () => {
    await assertFails(setDoc(doc(db('alice'), 'blocks', 'alice', 'list', 'bob'), {
      at: serverTimestamp(), extra: 'x'.repeat(200),
    }));
    await assertFails(setDoc(doc(db('alice'), 'blocks', 'alice', 'list', 'alice'), {
      at: serverTimestamp(),
    }));
    await assertFails(setDoc(doc(db('alice'), 'blocks', 'alice', 'list', 'bob'), {
      at: Timestamp.now(),
    }));
  });

  it('rejects non-deterministic friendship IDs and requests to someone I blocked', async () => {
    const req = {
      members: ['alice', 'bob'], from: 'alice', accepted: false,
      fromNick: 'Alice', fromColour: 0, createdAt: serverTimestamp(),
    };
    await assertFails(setDoc(doc(db('alice'), 'friendships', 'random_spam_id'), req));
    await assertSucceeds(setDoc(doc(db('alice'), 'blocks', 'alice', 'list', 'bob'), { at: serverTimestamp() }));
    await assertFails(setDoc(doc(db('alice'), 'friendships', 'alice_bob'), req));
  });

  it('rejects multi-year weeks, impossible dates, and mismatched weekEndsAt on party creation', async () => {
    await assertFails(setDoc(doc(db('alice'), 'parties', 'wide'), partyDoc('alice', players1('alice'), {
      weekStart: '2020-01-01', weekEnd: '2099-12-31',
    })));
    await assertFails(setDoc(doc(db('alice'), 'parties', 'badcal'), partyDoc('alice', players1('alice'), {
      weekStart: '2026-02-26', weekEnd: '2026-03-04', weekEndsAt: istEndOfDay(3),
    })));
    await assertFails(setDoc(doc(db('alice'), 'parties', 'badend'), partyDoc('alice', players1('alice'), {
      weekEndsAt: Timestamp.fromMillis(WEEK_ENDS_AT.toMillis() - 60000),
    })));
    await assertFails(setDoc(doc(db('alice'), 'parties', 'feb31'), partyDoc('alice', players1('alice'), {
      weekStart: '2026-02-31', weekEnd: '2026-03-06',
    })));
  });

  it('rejects a user blocked by the party creator from joining via an invite', async () => {
    await seedParty(P1, 'alice', players1('alice'));
    const exp = inMinutes(9);
    await admin((d) => setDoc(doc(d, 'invites', 'JOIN2345'), { partyId: P1, createdAt: Timestamp.now(), expiresAt: exp }));
    await admin((d) => updateDoc(doc(d, 'parties', P1), { invite: { code: 'JOIN2345', expiresAt: exp } }));
    await assertSucceeds(setDoc(doc(db('alice'), 'blocks', 'alice', 'list', 'bob'), { at: serverTimestamp() }));
    await assertFails(updateDoc(doc(db('bob'), 'parties', P1), { 'players.bob': { nick: 'Bob', colour: 1 } }));
    await assertSucceeds(updateDoc(doc(db('carol'), 'parties', P1), { 'players.carol': { nick: 'Carol', colour: 2 } }));
  });

  it('rejects pre-starting sessions for other days in the week while allowing a midnight-crossing hit', async () => {
    await seedParty(P1, 'alice', players1('alice'));
    await assertFails(setDoc(doc(db('alice'), 'sessions', `alice_${istDay(1)}_0`), sessionDoc('alice', istDay(1), 0)));
    await assertFails(setDoc(doc(db('alice'), 'sessions', `alice_${istDay(-1)}_0`), sessionDoc('alice', istDay(-1), 0)));
    // Yesterday's session started 30 minutes ago (within the party week) can still land after midnight.
    await seedOldSession('alice', 0, istDay(-1), P1);
    await assertSucceeds(setDoc(doc(db('alice'), 'parties', P1, 'hits', `alice_${istDay(-1)}_0`), hitDoc('alice', istDay(-1), 0, 0)));
  });
});
