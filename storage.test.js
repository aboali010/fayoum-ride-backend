// Storage rules tests. Run with:
//   npx firebase emulators:exec --only storage --project demo-no-project "node --test storage.test.js"
// (CI currently runs only the Firestore emulator suite; see docs/LAUNCH_READINESS_AR.md.)
const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after } = require("node:test");
const fs = require("node:fs");

let testEnv;
const DRIVER_UID = "driver_bob_456";
const OTHER_UID = "other_user_789";
const ADMIN_EMAIL = "hassanqatry6@gmail.com";
const [host, portStr] = (process.env.FIREBASE_STORAGE_EMULATOR_HOST || "127.0.0.1:9199").split(":");

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: process.env.GCP_PROJECT || "demo-no-project",
    storage: {
      rules: fs.readFileSync("./storage.rules", "utf8"),
      host,
      port: parseInt(portStr, 10),
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

test("driver documents are private to owner and admin", async () => {
  const driverStorage = testEnv.authenticatedContext(DRIVER_UID).storage();
  const otherStorage = testEnv.authenticatedContext(OTHER_UID).storage();
  const adminStorage = testEnv
    .authenticatedContext("admin_hassan_001", { email: ADMIN_EMAIL, email_verified: true })
    .storage();
  const path = `driver_documents/${DRIVER_UID}/driver_license`;
  const jpeg = { contentType: "image/jpeg" };

  await assertSucceeds(driverStorage.ref(path).putString("fake-jpeg-bytes", "raw", jpeg));
  await assertSucceeds(driverStorage.ref(path).getDownloadURL());
  await assertSucceeds(adminStorage.ref(path).getDownloadURL());
  await assertFails(otherStorage.ref(path).getDownloadURL());
  await assertFails(otherStorage.ref(path).putString("evil", "raw", jpeg));
  // Non-image content and unexpected file names are rejected.
  await assertFails(
    driverStorage.ref(path).putString("<html></html>", "raw", { contentType: "text/html" })
  );
  await assertFails(
    driverStorage.ref(`driver_documents/${DRIVER_UID}/evil`).putString("x", "raw", jpeg)
  );
});
