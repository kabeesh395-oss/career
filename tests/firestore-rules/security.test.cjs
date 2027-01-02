const { initializeTestEnvironment, assertSucceeds, assertFails } = require("@firebase/rules-unit-testing");
const { before, after, beforeEach, test } = require("node:test");
const fs = require("node:fs");

const PROJECT_ID = "demo-career-hub-ci";
let env;
const [host, port] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");

before(async () => {
  if (!process.env.FIRESTORE_EMULATOR_HOST) throw new Error("Run against the local Firestore emulator only");
  env = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { host, port: Number(port), rules: fs.readFileSync("./firestore.rules", "utf8") },
  });
});

after(async () => { if (env) await env.cleanup(); });
beforeEach(async () => { await env.clearFirestore(); });

function user(db, uid = "alice") { return db.collection("users").doc(uid); }

test("owner can create and update the current profile, skills and projects", async () => {
  const alice = user(env.authenticatedContext("alice").firestore());
  const profile = alice.collection("profile").doc("current");
  const skill = alice.collection("skills").doc("Kotlin");
  const project = alice.collection("projects").doc("project-1");
  for (const ref of [profile, skill, project]) {
    await assertSucceeds(ref.set({ value: "first" }));
    await assertSucceeds(ref.update({ value: "edited" }));
    await assertSucceeds(ref.get());
    await assertFails(ref.delete());
  }
  await assertSucceeds(alice.collection("skills").get());
  await assertSucceeds(alice.collection("projects").get());
});

test("cross-account and unauthenticated clients cannot read or mutate sync data", async () => {
  const owner = user(env.authenticatedContext("alice").firestore());
  const others = [user(env.authenticatedContext("bob").firestore()), user(env.unauthenticatedContext().firestore())];
  const paths = [["profile", "current"], ["skills", "Kotlin"], ["projects", "project-1"]];
  for (const [collection, id] of paths) {
    await assertSucceeds(owner.collection(collection).doc(id).set({ value: "private" }));
    for (const client of others) {
      const ref = client.collection(collection).doc(id);
      await assertFails(ref.get());
      await assertFails(ref.update({ value: "wrong owner" }));
      await assertFails(ref.delete());
      await assertFails(client.collection(collection).doc("new").set({ value: "wrong owner" }));
    }
  }
  for (const client of others) {
    await assertFails(client.collection("skills").get());
    await assertFails(client.collection("projects").get());
  }
});

test("scope stays narrow and existing owner application access remains available", async () => {
  const alice = user(env.authenticatedContext("alice").firestore());
  await assertFails(alice.collection("profile").doc("other").set({ value: "wrong path" }));
  await assertFails(alice.collection("interviews").doc("one").set({ value: "local only" }));
  const application = alice.collection("applications").doc("one");
  await assertSucceeds(application.set({ value: "owned" }));
  await assertSucceeds(application.get());
  const bob = user(env.authenticatedContext("bob").firestore());
  await assertFails(bob.collection("applications").doc("one").get());
});
