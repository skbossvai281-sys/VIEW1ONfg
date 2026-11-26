const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_1";
const BOB_UID = "bob_uid_2";
const OWNER_UID = "owner_uid_main";
const VIDEO_ADMIN_UID = "video_admin_uid";
const MON_ADMIN_UID = "mon_admin_uid";
const USER_ADMIN_UID = "user_admin_uid";
const SEC_ADMIN_UID = "sec_admin_uid";
const INVITED_ADMIN_UID = "invited_admin_uid";
const MAIN_OWNER_EMAIL = "skbossvai281@gmail.com";
const PINNED_OWNER_UID = "uknUIE6M36UuHcqNyb0GCuAzurx1";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function nowDate() {
  return new Date();
}

function validUser(uid, name = "Alice") {
  return {
    userId: uid,
    email: `${uid}@example.com`,
    displayName: name,
    username: `${name.toLowerCase()}_ch`,
    role: "user",
    accountStatus: "active",
    recentSearches: [],
    savedVideoIds: [],
    createdAt: nowDate(),
    updatedAt: nowDate(),
  };
}

function validChannel(uid, name = "Alice Studio") {
  return {
    ownerUid: uid,
    channelName: name,
    handle: `@${name.toLowerCase().replace(/\s+/g, "")}`,
    description: "Creator channel",
    subscriberCount: 0,
    totalViews: 0,
    videoCount: 0,
    isVerified: false,
    status: "active",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  };
}

function validVideo(uid, visibility = "public") {
  return {
    ownerUid: uid,
    creatorName: "Alice Studio",
    title: "Test Video",
    description: "Video description",
    videoUrl: "https://res.cloudinary.com/demo/video/upload/sample.mp4",
    thumbnailUrl: "https://res.cloudinary.com/demo/video/upload/sample.jpg",
    category: "Tech",
    tags: ["android", "view1on"],
    visibility,
    isShort: false,
    durationSeconds: 45,
    likesCount: 0,
    dislikesCount: 0,
    commentsCount: 0,
    sharesCount: 0,
    viewsCount: 0,
    status: "active",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  };
}

function validAdminRecord(uid, permissions, status = "active", assignedBy = OWNER_UID, email = `${uid}@view1on.com`) {
  return {
    userId: uid,
    name: `Admin ${uid}`,
    email,
    profileInfo: "Assigned operations team",
    roleLabel: "Task Admin",
    permissions,
    status,
    assignedByUid: assignedBy,
    invitationId: null,
    invitationAccepted: status === "active",
    emailVerified: true,
    createdAt: nowDate(),
    updatedAt: nowDate(),
  };
}

function ownerDb() {
  return testEnv.authenticatedContext(OWNER_UID, {
    email: MAIN_OWNER_EMAIL,
    email_verified: true,
  }).firestore();
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write videos or users", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("videos").where("visibility", "==", "public").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("creatorChannels").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("admins").doc(VIDEO_ADMIN_UID).get());
});

test("User profile: owner creates valid profile; cannot self-assign admin role; cross-user read blocked", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validUser(ALICE_UID)));

  // Shadow escalation attempt
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({ role: "admin", updatedAt: nowDate() })
  );

  // Cross-user PII read blocked
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
});

test("Creator Channel: enforces strictly one channel per UID", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(aliceDb.collection("creatorChannels").doc(ALICE_UID).set(validChannel(ALICE_UID)));
  await assertFails(aliceDb.collection("creatorChannels").doc("second_channel").set(validChannel(ALICE_UID)));
});

test("Single Main Owner Protection: locked ownerConfig, no second owner/superAdmin, no ownership transfer", async () => {
  const mainOwner = ownerDb();
  await assertSucceeds(mainOwner.collection("ownerConfig").doc("main").set({
    ownerUid: OWNER_UID,
    ownerEmail: MAIN_OWNER_EMAIL,
    locked: true,
    requireEmailVerificationForAdmins: true,
    alertOnUnfamiliarDevice: true,
    maxFailedLoginAttempts: 5,
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));

  // Second UID even with spoofed unverified or duplicate email claim cannot overwrite ownerConfig
  const attackerSameEmailDifferentUid = testEnv.authenticatedContext("hijack_uid", {
    email: MAIN_OWNER_EMAIL,
    email_verified: true,
  }).firestore();
  await assertFails(attackerSameEmailDifferentUid.collection("ownerConfig").doc("main").update({
    ownerUid: "hijack_uid",
    updatedAt: nowDate(),
  }));

  // Main Owner cannot transfer ownership or delete ownerConfig
  await assertFails(mainOwner.collection("ownerConfig").doc("main").update({
    ownerUid: BOB_UID,
    updatedAt: nowDate(),
  }));
  await assertFails(mainOwner.collection("ownerConfig").doc("main").delete());

  // Legacy superAdmins collection is strictly locked (no second super admin allowed)
  await assertFails(mainOwner.collection("superAdmins").doc(BOB_UID).set({
    userId: BOB_UID,
    assignedByUid: OWNER_UID,
    createdAt: nowDate(),
  }));
});

test("Pinned Admin UID uknUIE6M36UuHcqNyb0GCuAzurx1 has Main Owner authority and tamper protection", async () => {
  const pinnedOwnerDb = testEnv.authenticatedContext(PINNED_OWNER_UID).firestore();

  // Pinned UID can initialize & lock ownerConfig/main, create admins, and update platform settings
  await assertSucceeds(pinnedOwnerDb.collection("ownerConfig").doc("main").set({
    ownerUid: PINNED_OWNER_UID,
    ownerEmail: MAIN_OWNER_EMAIL,
    locked: true,
    requireEmailVerificationForAdmins: true,
    alertOnUnfamiliarDevice: true,
    maxFailedLoginAttempts: 5,
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));
  await assertSucceeds(pinnedOwnerDb.collection("admins").doc(VIDEO_ADMIN_UID).set(
    validAdminRecord(VIDEO_ADMIN_UID, ["VIDEO"], "active", PINNED_OWNER_UID)
  ));
  await assertSucceeds(pinnedOwnerDb.collection("admins").doc(USER_ADMIN_UID).set(
    validAdminRecord(USER_ADMIN_UID, ["USER"], "active", PINNED_OWNER_UID)
  ));

  // Nobody (not even USER admin) can add PINNED_OWNER_UID to admins or suspend PINNED_OWNER_UID user doc
  await assertSucceeds(pinnedOwnerDb.collection("users").doc(PINNED_OWNER_UID).set(validUser(PINNED_OWNER_UID, "MainOwner")));
  await assertFails(pinnedOwnerDb.collection("admins").doc(PINNED_OWNER_UID).set(
    validAdminRecord(PINNED_OWNER_UID, ["VIDEO"], "active", PINNED_OWNER_UID)
  ));
  const userAdminDb = testEnv.authenticatedContext(USER_ADMIN_UID).firestore();
  await assertFails(userAdminDb.collection("users").doc(PINNED_OWNER_UID).update({
    accountStatus: "suspended",
    updatedAt: nowDate(),
  }));
});

test("Admin Management & Privilege Escalation Guard: only Main Owner adds/edits/deletes admins; admins cannot self-promote or touch Owner", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("ownerConfig").doc("main").set({
      ownerUid: OWNER_UID,
      ownerEmail: MAIN_OWNER_EMAIL,
      locked: true,
      requireEmailVerificationForAdmins: true,
      alertOnUnfamiliarDevice: true,
      maxFailedLoginAttempts: 5,
      createdAt: nowDate(),
      updatedAt: nowDate(),
    });
    await db.collection("users").doc(OWNER_UID).set(validUser(OWNER_UID, "MainOwner"));
    await db.collection("users").doc(ALICE_UID).set(validUser(ALICE_UID, "Alice"));
    await db.collection("admins").doc(USER_ADMIN_UID).set(validAdminRecord(USER_ADMIN_UID, ["USER"]));
  });

  const mainOwner = ownerDb();
  // Main Owner assigns VIDEO permission to VIDEO_ADMIN_UID
  await assertSucceeds(mainOwner.collection("admins").doc(VIDEO_ADMIN_UID).set(
    validAdminRecord(VIDEO_ADMIN_UID, ["VIDEO"])
  ));

  // Regular User Admin CANNOT add new admins, edit own permissions, or delete admins
  const userAdminDb = testEnv.authenticatedContext(USER_ADMIN_UID).firestore();
  await assertFails(userAdminDb.collection("admins").doc(BOB_UID).set(
    validAdminRecord(BOB_UID, ["MONETIZATION"], "active", USER_ADMIN_UID)
  ));
  await assertFails(userAdminDb.collection("admins").doc(USER_ADMIN_UID).update({
    permissions: ["USER", "MONETIZATION", "PAYMENT"],
    updatedAt: nowDate(),
  }));
  await assertFails(userAdminDb.collection("admins").doc(VIDEO_ADMIN_UID).delete());

  // User Admin CAN suspend regular user Alice, but CANNOT suspend Main Owner!
  await assertSucceeds(userAdminDb.collection("users").doc(ALICE_UID).update({
    accountStatus: "suspended",
    updatedAt: nowDate(),
  }));
  await assertFails(userAdminDb.collection("users").doc(OWNER_UID).update({
    accountStatus: "suspended",
    updatedAt: nowDate(),
  }));
});

test("Strict 12-Permission Boundary & Suspended/Blocked Admin Enforcement", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("creatorChannels").doc(ALICE_UID).set({
      ...validChannel(ALICE_UID),
      subscriberCount: 10,
      totalViews: 100,
    });
    await db.collection("videos").doc("vid_1").set(validVideo(ALICE_UID, "public"));
    await db.collection("monetization").doc(ALICE_UID).set({
      userId: ALICE_UID,
      channelName: "Alice Studio",
      status: "pending",
      estimatedEarningsCents: 0,
      createdAt: nowDate(),
      updatedAt: nowDate(),
    });
    await db.collection("admins").doc(VIDEO_ADMIN_UID).set(validAdminRecord(VIDEO_ADMIN_UID, ["VIDEO"], "active"));
    await db.collection("admins").doc(MON_ADMIN_UID).set(validAdminRecord(MON_ADMIN_UID, ["MONETIZATION"], "blocked"));
  });

  const videoAdminDb = testEnv.authenticatedContext(VIDEO_ADMIN_UID).firestore();
  // VIDEO admin CAN remove a video
  await assertSucceeds(videoAdminDb.collection("videos").doc("vid_1").update({
    status: "removed",
    updatedAt: nowDate(),
  }));
  // VIDEO admin CANNOT approve monetization or alter settings or write payments
  await assertFails(videoAdminDb.collection("monetization").doc(ALICE_UID).update({
    status: "approved",
    reviewNote: "Unauthorized",
    updatedAt: nowDate(),
  }));
  await assertFails(videoAdminDb.collection("settings").doc("global").set({
    uploadsEnabled: false,
    monetizationEnabled: true,
    minSubscribersForMonetization: 1,
    minViewsForMonetization: 5,
    updatedAt: nowDate(),
  }));
  await assertFails(videoAdminDb.collection("paymentRecords").doc("pay_1").set({
    userId: ALICE_UID,
    channelName: "Alice Studio",
    amountCents: 5000,
    payoutMethod: "Wire",
    status: "paid",
    processedByUid: VIDEO_ADMIN_UID,
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));

  // Blocked MONETIZATION admin CANNOT review monetization even though MONETIZATION is in permissions
  const blockedMonAdminDb = testEnv.authenticatedContext(MON_ADMIN_UID).firestore();
  await assertFails(blockedMonAdminDb.collection("monetization").doc(ALICE_UID).update({
    status: "approved",
    reviewNote: "Blocked admin attempt",
    updatedAt: nowDate(),
  }));
});

test("Invited Admin Activation requires verified matching email and locks permissions", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("admins").doc(INVITED_ADMIN_UID).set(
      validAdminRecord(INVITED_ADMIN_UID, ["SUPPORT"], "invited", OWNER_UID, "support.invite@view1on.com")
    );
  });

  // Unverified email cannot activate
  const unverifiedDb = testEnv.authenticatedContext(INVITED_ADMIN_UID, {
    email: "support.invite@view1on.com",
    email_verified: false,
  }).firestore();
  await assertFails(unverifiedDb.collection("admins").doc(INVITED_ADMIN_UID).update({
    status: "active",
    invitationAccepted: true,
    emailVerified: true,
    updatedAt: nowDate(),
  }));

  // Verified email trying to escalate permissions during activation fails
  const verifiedDb = testEnv.authenticatedContext(INVITED_ADMIN_UID, {
    email: "support.invite@view1on.com",
    email_verified: true,
  }).firestore();
  await assertFails(verifiedDb.collection("admins").doc(INVITED_ADMIN_UID).update({
    status: "active",
    invitationAccepted: true,
    emailVerified: true,
    permissions: ["SUPPORT", "PAYMENT"],
    updatedAt: nowDate(),
  }));

  // Verified email accepting exact assigned permissions succeeds
  await assertSucceeds(verifiedDb.collection("admins").doc(INVITED_ADMIN_UID).update({
    status: "active",
    invitationAccepted: true,
    emailVerified: true,
    updatedAt: nowDate(),
  }));
});

test("Immutable Audit, Login, Activity Logs & Owner Remote Session Revocation", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("admins").doc(SEC_ADMIN_UID).set(
      validAdminRecord(SEC_ADMIN_UID, ["SECURITY_MONITORING"], "active")
    );
  });

  const secAdminDb = testEnv.authenticatedContext(SEC_ADMIN_UID).firestore();
  // Create session
  await assertSucceeds(secAdminDb.collection("adminSessions").doc("sess_1").set({
    adminUid: SEC_ADMIN_UID,
    adminEmail: "sec@view1on.com",
    sessionId: "sess_1",
    deviceId: "dev_abc12345",
    deviceType: "Android Device",
    deviceName: "Pixel 9 (Android 15)",
    ipAddress: "10.0.2.15",
    networkType: "Wi-Fi",
    active: true,
    revokedByOwner: false,
    isUnfamiliarDevice: false,
    loginAt: nowDate(),
    lastSeenAt: nowDate(),
  }));

  // Security admin creates immutable activity log, cannot update or delete it
  await assertSucceeds(secAdminDb.collection("adminActivityLogs").doc("act_1").set({
    adminUid: SEC_ADMIN_UID,
    adminEmail: "sec@view1on.com",
    sessionId: "sess_1",
    deviceId: "dev_abc12345",
    deviceType: "Android Device",
    deviceName: "Pixel 9 (Android 15)",
    pageOpened: "Security Alerts",
    actionUsed: "VIEW_ALERTS",
    permissionUsed: "SECURITY_MONITORING",
    details: "Opened security monitoring dashboard",
    timestamp: nowDate(),
  }));
  await assertFails(secAdminDb.collection("adminActivityLogs").doc("act_1").update({ details: "tampered" }));
  await assertFails(secAdminDb.collection("adminActivityLogs").doc("act_1").delete());

  // Main Owner revokes session remotely; Security admin CANNOT un-revoke their own session
  const mainOwner = ownerDb();
  await assertSucceeds(mainOwner.collection("adminSessions").doc("sess_1").update({
    active: false,
    revokedByOwner: true,
    lastSeenAt: nowDate(),
  }));
  await assertFails(secAdminDb.collection("adminSessions").doc("sess_1").update({
    active: true,
    lastSeenAt: nowDate(),
  }));
});

test("Original Views: blocks owner self-view, short watch, duplicate view, and view count inflation", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("creatorChannels").doc(ALICE_UID).set(validChannel(ALICE_UID));
    await db.collection("videos").doc("vid_eng_1").set(validVideo(ALICE_UID, "public"));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Owner cannot record view on their own video
  await assertFails(
    aliceDb.collection("videos").doc("vid_eng_1").collection("views").doc(ALICE_UID).set({
      videoId: "vid_eng_1",
      viewerUid: ALICE_UID,
      ownerUid: ALICE_UID,
      watchDurationMs: 6000,
      videoDurationMs: 45000,
      createdAt: nowDate(),
    })
  );

  // Sub-threshold watch time (< 2000ms) is rejected
  await assertFails(
    bobDb.collection("videos").doc("vid_eng_1").collection("views").doc(BOB_UID).set({
      videoId: "vid_eng_1",
      viewerUid: BOB_UID,
      ownerUid: ALICE_UID,
      watchDurationMs: 1200,
      videoDurationMs: 45000,
      createdAt: nowDate(),
    })
  );

  // Genuine active view from another user >= 5000ms succeeds once
  await assertSucceeds(
    bobDb.collection("videos").doc("vid_eng_1").collection("views").doc(BOB_UID).set({
      videoId: "vid_eng_1",
      viewerUid: BOB_UID,
      ownerUid: ALICE_UID,
      watchDurationMs: 5500,
      videoDurationMs: 45000,
      createdAt: nowDate(),
    })
  );
  await assertSucceeds(bobDb.collection("videos").doc("vid_eng_1").update({ viewsCount: 1 }));

  // Duplicate view write / update / delete / +2 inflation all fail
  await assertFails(
    bobDb.collection("videos").doc("vid_eng_1").collection("views").doc(BOB_UID).set({
      videoId: "vid_eng_1",
      viewerUid: BOB_UID,
      ownerUid: ALICE_UID,
      watchDurationMs: 9000,
      videoDurationMs: 45000,
      createdAt: nowDate(),
    })
  );
  await assertFails(
    bobDb.collection("videos").doc("vid_eng_1").collection("views").doc(BOB_UID).delete()
  );
  await assertFails(bobDb.collection("videos").doc("vid_eng_1").update({ viewsCount: 3 }));
});

test("Original Likes & Shares: 1 per user per video; prevents impersonation and share-count spam", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("creatorChannels").doc(ALICE_UID).set(validChannel(ALICE_UID));
    await db.collection("videos").doc("vid_eng_2").set(validVideo(ALICE_UID, "public"));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Bob can like under his own UID, cannot impersonate Alice
  await assertSucceeds(
    bobDb.collection("videos").doc("vid_eng_2").collection("likes").doc(BOB_UID).set({
      videoId: "vid_eng_2",
      userId: BOB_UID,
      reaction: "like",
      createdAt: nowDate(),
    })
  );
  await assertFails(
    bobDb.collection("videos").doc("vid_eng_2").collection("likes").doc(ALICE_UID).set({
      videoId: "vid_eng_2",
      userId: ALICE_UID,
      reaction: "like",
      createdAt: nowDate(),
    })
  );

  // Bob can record 1 verified share and increment sharesCount by +1
  await assertSucceeds(
    bobDb.collection("videos").doc("vid_eng_2").collection("shares").doc(BOB_UID).set({
      videoId: "vid_eng_2",
      userId: BOB_UID,
      shareChannel: "system_share",
      createdAt: nowDate(),
    })
  );
  await assertSucceeds(bobDb.collection("videos").doc("vid_eng_2").update({ sharesCount: 1 }));

  // Duplicate share overwrite and +2 inflation fail
  await assertFails(
    bobDb.collection("videos").doc("vid_eng_2").collection("shares").doc(BOB_UID).set({
      videoId: "vid_eng_2",
      userId: BOB_UID,
      shareChannel: "whatsapp",
      createdAt: nowDate(),
    })
  );
  await assertFails(bobDb.collection("videos").doc("vid_eng_2").update({ sharesCount: 3 }));
});

test("Original Comments: author can edit with edited=true; non-author cannot edit; owner/author can delete", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("creatorChannels").doc(ALICE_UID).set(validChannel(ALICE_UID));
    await db.collection("videos").doc("vid_eng_3").set(validVideo(ALICE_UID, "public"));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext("charlie_uid_3").firestore();

  const bobCommentRef = bobDb.collection("videos").doc("vid_eng_3").collection("comments").doc("c_bob_1");
  await assertSucceeds(
    bobCommentRef.set({
      videoId: "vid_eng_3",
      authorUid: BOB_UID,
      authorName: "Bob",
      text: "First real comment",
      edited: false,
      status: "active",
      createdAt: nowDate(),
      updatedAt: nowDate(),
    })
  );

  // Author can edit text and set edited=true
  await assertSucceeds(
    bobCommentRef.update({
      text: "Edited real comment",
      edited: true,
      updatedAt: nowDate(),
    })
  );

  // Video owner (Alice) and third user (Charlie) CANNOT edit Bob's comment
  await assertFails(
    aliceDb.collection("videos").doc("vid_eng_3").collection("comments").doc("c_bob_1").update({
      text: "Tampered by owner",
      edited: true,
      updatedAt: nowDate(),
    })
  );
  await assertFails(
    charlieDb.collection("videos").doc("vid_eng_3").collection("comments").doc("c_bob_1").delete()
  );

  // Video owner CAN moderate/delete comment on their video
  await assertSucceeds(
    aliceDb.collection("videos").doc("vid_eng_3").collection("comments").doc("c_bob_1").delete()
  );
});

test("Original Followers: allows real follower record and blocks self-follow", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("creatorChannels").doc(ALICE_UID).set(validChannel(ALICE_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Self-follow blocked
  await assertFails(
    aliceDb.collection("creatorChannels").doc(ALICE_UID).collection("followers").doc(ALICE_UID).set({
      creatorUid: ALICE_UID,
      followerUid: ALICE_UID,
      followerName: "Alice",
      createdAt: nowDate(),
    })
  );

  // Bob can follow and unfollow Alice's channel
  const bobFollowerRef = bobDb.collection("creatorChannels").doc(ALICE_UID).collection("followers").doc(BOB_UID);
  await assertSucceeds(
    bobFollowerRef.set({
      creatorUid: ALICE_UID,
      followerUid: BOB_UID,
      followerName: "Bob",
      createdAt: nowDate(),
    })
  );
  await assertFails(bobFollowerRef.update({ followerName: "Spoofed" }));
  await assertSucceeds(bobFollowerRef.delete());
});

test("Complete Admin 16-Section Rules: Posts, Categories, FAQs, NotificationCampaigns, Likes moderation, and App Settings", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("admins").doc("content_mod_1").set(validAdminRecord("content_mod_1", ["CONTENT_MODERATION", "SUPPORT", "NOTIFICATION"]));
    await db.collection("creatorChannels").doc(ALICE_UID).set(validChannel(ALICE_UID));
    await db.collection("videos").doc("vid_mod_1").set(validVideo(ALICE_UID, "public"));
    await db.collection("videos").doc("vid_mod_1").collection("likes").doc(BOB_UID).set({
      videoId: "vid_mod_1",
      userId: BOB_UID,
      reaction: "like",
      createdAt: nowDate(),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const modDb = testEnv.authenticatedContext("content_mod_1").firestore();
  const pinnedOwnerDb = testEnv.authenticatedContext(PINNED_OWNER_UID).firestore();

  // Regular user cannot create/delete Categories or FAQs or NotificationCampaigns or App Settings
  await assertFails(aliceDb.collection("categories").doc("cat_1").set({
    name: "Gaming",
    status: "active",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));
  await assertFails(aliceDb.collection("faqs").doc("faq_1").set({
    question: "How?",
    answer: "Use VIEW1ON",
    category: "General",
    status: "active",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));
  await assertFails(aliceDb.collection("settings").doc("global").set({
    appName: "VIEW1ON",
    maintenanceMode: true,
    uploadsEnabled: false,
    monetizationEnabled: true,
    minSubscribersForMonetization: 1,
    minViewsForMonetization: 5,
    updatedAt: nowDate(),
  }));

  // Content Moderator can create/edit/delete Posts & Categories, FAQ (via SUPPORT perm), Campaigns (via NOTIFICATION), and remove fake video likes
  await assertSucceeds(modDb.collection("posts").doc("post_1").set({
    ownerUid: "content_mod_1",
    authorName: "VIEW1ON Official",
    caption: "Welcome post",
    category: "General",
    likesCount: 0,
    commentsCount: 0,
    sharesCount: 0,
    featured: true,
    status: "active",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));
  await assertSucceeds(modDb.collection("categories").doc("cat_tech").set({
    name: "Technology",
    description: "Tech videos",
    status: "active",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));
  await assertSucceeds(modDb.collection("faqs").doc("faq_1").set({
    question: "How to earn?",
    answer: "Apply in Monetization tab.",
    category: "Monetization",
    status: "active",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));
  await assertSucceeds(modDb.collection("notificationCampaigns").doc("cmp_1").set({
    actorUid: "content_mod_1",
    actorName: "Moderator",
    targetScope: "all",
    type: "announcement",
    title: "Maintenance",
    body: "Window tonight",
    recipientCount: 10,
    createdAt: nowDate(),
  }));
  await assertSucceeds(modDb.collection("videos").doc("vid_mod_1").collection("likes").doc(BOB_UID).delete());

  // Signed-in regular user CAN read categories & faqs, CANNOT tamper with campaign logs
  await assertSucceeds(aliceDb.collection("categories").doc("cat_tech").get());
  await assertSucceeds(aliceDb.collection("faqs").doc("faq_1").get());
  await assertFails(modDb.collection("notificationCampaigns").doc("cmp_1").delete());

  // Main Owner CAN save full expanded 14-field App Settings
  await assertSucceeds(pinnedOwnerDb.collection("settings").doc("global").set({
    appName: "VIEW1ON",
    appDescription: "Original creator video hub",
    contactEmail: "support@view1on.com",
    maintenanceMode: false,
    registrationEnabled: true,
    uploadsEnabled: true,
    monetizationEnabled: true,
    minSubscribersForMonetization: 1,
    minViewsForMonetization: 5,
    maxVideoSizeMb: 500,
    maxVideoDurationSeconds: 1800,
    defaultUserRole: "user",
    adRevenueCents: 12500,
    updatedAt: nowDate(),
  }));
});

test("Channel System Rules: single channel per user, unique @username handles, profile link, and post comments", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Create Alice profile first
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set({
    userId: ALICE_UID,
    displayName: "Alice",
    username: "alice_creator",
    role: "user",
    accountStatus: "active",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));

  // Create full Channel payload on creatorChannels/{ALICE_UID} + reserve unique @techbangla handle
  await assertSucceeds(aliceDb.collection("creatorChannels").doc(ALICE_UID).set({
    userId: ALICE_UID,
    ownerUid: ALICE_UID,
    channelName: "Tech Bangla",
    username: "@techbangla",
    handle: "@techbangla",
    profilePhoto: "https://res.cloudinary.com/demo/image/upload/avatar.jpg",
    coverPhoto: "https://res.cloudinary.com/demo/image/upload/banner.jpg",
    avatarUrl: "https://res.cloudinary.com/demo/image/upload/avatar.jpg",
    bannerUrl: "https://res.cloudinary.com/demo/image/upload/banner.jpg",
    description: "Bangla tech reviews and tutorials",
    category: "Tech",
    subscribers: 0,
    subscriberCount: 0,
    totalViews: 0,
    totalVideos: 0,
    videoCount: 0,
    isVerified: false,
    status: "active",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));

  await assertSucceeds(aliceDb.collection("channelHandles").doc("techbangla").set({
    channelId: ALICE_UID,
    ownerUid: ALICE_UID,
    username: "@techbangla",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));

  // Link channelId onto Alice's user account
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).update({
    channelId: ALICE_UID,
    updatedAt: nowDate(),
  }));

  // User CANNOT create a second channel under a different ID
  await assertFails(aliceDb.collection("creatorChannels").doc("alice_second_channel").set({
    userId: ALICE_UID,
    ownerUid: ALICE_UID,
    channelName: "Second Channel",
    username: "@secondchan",
    handle: "@secondchan",
    subscriberCount: 0,
    totalViews: 0,
    videoCount: 0,
    isVerified: false,
    status: "active",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));

  // Bob CANNOT claim Alice's already-taken @techbangla handle
  await assertFails(bobDb.collection("channelHandles").doc("techbangla").set({
    channelId: BOB_UID,
    ownerUid: BOB_UID,
    username: "@techbangla",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));

  // Bob CANNOT edit or delete Alice's channel or handle
  await assertFails(bobDb.collection("creatorChannels").doc(ALICE_UID).update({
    channelName: "Hijacked",
    updatedAt: nowDate(),
  }));
  await assertFails(bobDb.collection("channelHandles").doc("techbangla").delete());

  // Bob CAN subscribe (incrementing both subscriberCount & subscribers)
  await assertSucceeds(bobDb.collection("creatorChannels").doc(ALICE_UID).update({
    subscriberCount: 1,
    subscribers: 1,
  }));

  // Alice CAN update her own channel and swap handle
  await assertSucceeds(aliceDb.collection("creatorChannels").doc(ALICE_UID).update({
    channelName: "Tech Bangla Pro",
    username: "@techbanglapro",
    handle: "@techbanglapro",
    category: "Education",
    updatedAt: nowDate(),
  }));
  await assertSucceeds(aliceDb.collection("channelHandles").doc("techbangla").delete());
  await assertSucceeds(aliceDb.collection("channelHandles").doc("techbanglapro").set({
    channelId: ALICE_UID,
    ownerUid: ALICE_UID,
    username: "@techbanglapro",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));

  // Alice creates a Community Post and Bob likes & comments on it
  await assertSucceeds(aliceDb.collection("posts").doc("chan_post_1").set({
    ownerUid: ALICE_UID,
    authorName: "Tech Bangla Pro",
    caption: "New tutorial dropping tonight!",
    category: "Tech",
    likesCount: 0,
    commentsCount: 0,
    sharesCount: 0,
    featured: false,
    status: "active",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));
  await assertSucceeds(bobDb.collection("posts").doc("chan_post_1").collection("likes").doc(BOB_UID).set({
    userId: BOB_UID,
    reaction: "like",
    createdAt: nowDate(),
  }));
  await assertSucceeds(bobDb.collection("posts").doc("chan_post_1").update({
    likesCount: 1,
  }));
  await assertSucceeds(bobDb.collection("posts").doc("chan_post_1").collection("comments").doc("pc_bob_1").set({
    authorUid: BOB_UID,
    authorName: "Bob",
    text: "Subscribed and excited!",
    edited: false,
    status: "active",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));
  await assertSucceeds(bobDb.collection("posts").doc("chan_post_1").update({
    commentsCount: 1,
  }));
});

test("Media Upload System Rules: user with profile can upload image post & video with file metadata; blocks spoofed UID or oversized files", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Alice creates a basic user profile without a creatorChannel yet
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validUser(ALICE_UID, "Alice")));

  // Alice can publish an uploaded image post with hashtags, publicUserId, mimeType, fileSizeBytes <= 15MB
  await assertSucceeds(aliceDb.collection("posts").doc("upload_img_1").set({
    ownerUid: ALICE_UID,
    publicUserId: "alice_ch",
    authorName: "Alice",
    caption: "Sunset vibes #nova #photography",
    hashtags: ["nova", "photography"],
    mediaType: "image",
    imageUrl: "https://firebasestorage.googleapis.com/v0/b/view1on.firebasestorage.app/o/uploads%2Falice%2Fphoto.jpg?alt=media",
    fileSizeBytes: 2450120,
    mimeType: "image/jpeg",
    category: "Vlogs",
    likesCount: 0,
    commentsCount: 0,
    sharesCount: 0,
    featured: false,
    status: "active",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));

  // Alice can publish an uploaded video with publicUserId & file metadata even before creating creatorChannel
  await assertSucceeds(aliceDb.collection("videos").doc("upload_vid_1").set({
    ...validVideo(ALICE_UID, "public"),
    publicUserId: "alice_ch",
    fileSizeBytes: 18400100,
    mimeType: "video/mp4",
  }));

  // Spoofing ownerUid is rejected
  await assertFails(bobDb.collection("posts").doc("spoof_post_1").set({
    ownerUid: ALICE_UID,
    publicUserId: "alice_ch",
    authorName: "Bob Spoof",
    caption: "Spoofed upload",
    hashtags: ["fake"],
    mediaType: "image",
    imageUrl: "https://firebasestorage.googleapis.com/v0/b/view1on.firebasestorage.app/o/spoof.jpg?alt=media",
    fileSizeBytes: 120000,
    mimeType: "image/jpeg",
    category: "Vlogs",
    likesCount: 0,
    commentsCount: 0,
    sharesCount: 0,
    featured: false,
    status: "active",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));

  // Oversized image (> 15 MB) is rejected by Firestore rules
  await assertFails(aliceDb.collection("posts").doc("oversized_img_1").set({
    ownerUid: ALICE_UID,
    publicUserId: "alice_ch",
    authorName: "Alice",
    caption: "Too big",
    mediaType: "image",
    imageUrl: "https://firebasestorage.googleapis.com/v0/b/view1on.firebasestorage.app/o/huge.png?alt=media",
    fileSizeBytes: 20 * 1024 * 1024,
    mimeType: "image/png",
    category: "Vlogs",
    likesCount: 0,
    commentsCount: 0,
    sharesCount: 0,
    featured: false,
    status: "active",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));

  // Oversized video (> 100 MB) is rejected by Firestore rules
  await assertFails(aliceDb.collection("videos").doc("oversized_vid_1").set({
    ...validVideo(ALICE_UID, "public"),
    publicUserId: "alice_ch",
    fileSizeBytes: 120 * 1024 * 1024,
    mimeType: "video/mp4",
  }));
});

test("Enterprise Security Rules: blocks javascript:/http URLs, anonymous auth, post share inflation, self-featuring, unverified admin, and client AI/backup writes", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).set(validUser(ALICE_UID, "Alice"));
    await db.collection("creatorChannels").doc(ALICE_UID).set(validChannel(ALICE_UID));
    await db.collection("admins").doc(VIDEO_ADMIN_UID).set(validAdminRecord(VIDEO_ADMIN_UID, ["VIDEO"], "active"));
    await db.collection("admins").doc(SEC_ADMIN_UID).set(validAdminRecord(SEC_ADMIN_UID, ["SECURITY_MONITORING"], "active"));
    await db.collection("posts").doc("post_sec_1").set({
      ownerUid: ALICE_UID,
      authorName: "Alice",
      caption: "Legit post",
      category: "Tech",
      likesCount: 0,
      commentsCount: 0,
      sharesCount: 0,
      featured: false,
      status: "active",
      createdAt: nowDate(),
      updatedAt: nowDate(),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const mainOwner = ownerDb();
  const secAdminDb = testEnv.authenticatedContext(SEC_ADMIN_UID, { email_verified: true }).firestore();

  // 1. Anonymous Firebase Auth tokens must be rejected by default
  const anonDb = testEnv.authenticatedContext("anon_uid_99", {
    firebase: { sign_in_provider: "anonymous" },
  }).firestore();
  await assertFails(anonDb.collection("videos").where("visibility", "==", "public").get());
  await assertFails(anonDb.collection("users").doc("anon_uid_99").set(validUser("anon_uid_99", "Anon")));

  // 2. javascript: / data: / insecure http:// URLs blocked on Videos, Posts, Channels
  await assertFails(aliceDb.collection("videos").doc("xss_vid_1").set({
    ...validVideo(ALICE_UID, "public"),
    videoUrl: "javascript:alert(document.cookie)",
  }));
  await assertFails(aliceDb.collection("posts").doc("xss_post_1").set({
    ownerUid: ALICE_UID,
    authorName: "Alice",
    caption: "Unsafe URL test",
    imageUrl: "http://insecure.example.com/payload.jpg",
    category: "Tech",
    likesCount: 0,
    commentsCount: 0,
    sharesCount: 0,
    featured: false,
    status: "active",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));

  // 3. Regular user cannot self-feature a video or post on create
  await assertFails(aliceDb.collection("videos").doc("self_feat_vid").set({
    ...validVideo(ALICE_UID, "public"),
    featured: true,
  }));
  await assertFails(aliceDb.collection("posts").doc("self_feat_post").set({
    ownerUid: ALICE_UID,
    authorName: "Alice",
    caption: "Trying to self-feature",
    category: "Tech",
    likesCount: 0,
    commentsCount: 0,
    sharesCount: 0,
    featured: true,
    status: "active",
    createdAt: nowDate(),
    updatedAt: nowDate(),
  }));

  // 4. Post sharesCount arbitrary inflation is blocked; +1 increment succeeds
  await assertFails(bobDb.collection("posts").doc("post_sec_1").update({ sharesCount: 5000 }));
  await assertSucceeds(bobDb.collection("posts").doc("post_sec_1").update({ sharesCount: 1 }));

  // 5. Admin with email_verified == false in token is blocked even if admin record exists
  const unverifiedTokenAdmin = testEnv.authenticatedContext(VIDEO_ADMIN_UID, {
    email: "videoadmin@view1on.com",
    email_verified: false,
  }).firestore();
  await assertFails(unverifiedTokenAdmin.collection("videos").doc("vid_by_unverified").set(validVideo(ALICE_UID)));

  // 6. Client writes to AI/API rate limits, replay nonces, AI audit logs, security backups, security events, and user sessions are strictly denied
  await assertFails(mainOwner.collection("aiRateLimits").doc(ALICE_UID).set({ count: 0 }));
  await assertFails(mainOwner.collection("apiRateLimits").doc("k1").set({ count: 0 }));
  await assertFails(mainOwner.collection("replayNonces").doc("n1").set({ used: true }));
  await assertFails(aliceDb.collection("replayNonces").doc("n1").get());
  await assertFails(secAdminDb.collection("aiAuditLogs").doc("ai_log_1").set({ action: "spoof" }));
  await assertFails(secAdminDb.collection("securityBackups").doc("bkp_1").set({ totalDocs: 1 }));
  await assertFails(mainOwner.collection("securityBackups").doc("bkp_1").set({ totalDocs: 1 }));
  await assertFails(secAdminDb.collection("securityEvents").doc("ev_1").set({ eventType: "spoof" }));
  await assertFails(aliceDb.collection("userSessions").doc("usess_1").set({ userId: ALICE_UID }));

  // Main Owner & Security Monitoring Admin CAN read aiAuditLogs & securityEvents; only Main Owner reads securityBackups
  await assertSucceeds(secAdminDb.collection("aiAuditLogs").get());
  await assertSucceeds(secAdminDb.collection("securityEvents").get());
  await assertSucceeds(mainOwner.collection("securityBackups").get());
  await assertFails(secAdminDb.collection("securityBackups").get());
  await assertFails(aliceDb.collection("aiAuditLogs").get());
  await assertFails(aliceDb.collection("securityEvents").get());
});

test("App Lifecycle & Control Rules: owner deviceSessions multi-device control, immutable crashReports, and cross-user isolation", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).set(validUser(ALICE_UID, "Alice"));
    await db.collection("admins").doc(SEC_ADMIN_UID).set(validAdminRecord(SEC_ADMIN_UID, ["SECURITY_MONITORING"], "active"));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const secAdminDb = testEnv.authenticatedContext(SEC_ADMIN_UID, { email_verified: true }).firestore();

  const aliceDeviceRef = aliceDb.collection("users").doc(ALICE_UID).collection("deviceSessions").doc("dev_alice_pixel");
  await assertSucceeds(aliceDeviceRef.set({
    userId: ALICE_UID,
    deviceId: "dev_alice_pixel",
    deviceName: "Google Pixel 9 (Android 15)",
    deviceType: "Android Device",
    osVersion: "Android 15",
    networkType: "Wi-Fi",
    appVersion: "1.0",
    active: true,
    revoked: false,
    createdAt: nowDate(),
    lastSeenAt: nowDate(),
  }));

  // Alice can revoke or heartbeat her own device session
  await assertSucceeds(aliceDeviceRef.update({
    active: false,
    revoked: true,
    lastSeenAt: nowDate(),
  }));

  // Bob CANNOT read, create, update, or delete Alice's device sessions
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("deviceSessions").doc("dev_alice_pixel").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("deviceSessions").doc("dev_spoof").set({
    userId: ALICE_UID,
    deviceId: "dev_spoof",
    deviceName: "Fake Device",
    deviceType: "Android Device",
    osVersion: "Android 15",
    networkType: "Wi-Fi",
    appVersion: "1.0",
    active: true,
    revoked: false,
    createdAt: nowDate(),
    lastSeenAt: nowDate(),
  }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("deviceSessions").doc("dev_alice_pixel").delete());

  // Security Monitoring Admin CAN read user deviceSessions
  await assertSucceeds(secAdminDb.collection("users").doc(ALICE_UID).collection("deviceSessions").get());

  // Alice can write immutable sanitized crashReports; updates are blocked; Bob denied
  const crashRef = aliceDb.collection("users").doc(ALICE_UID).collection("crashReports").doc("err_001");
  await assertSucceeds(crashRef.set({
    userId: ALICE_UID,
    source: "HomeFeed",
    errorType: "FirebaseFirestoreException",
    sanitizedMessage: "Connection interrupted during feed sync.",
    appVersion: "1.0",
    lifecyclePhase: "RESUMED",
    isFatal: false,
    createdAt: nowDate(),
  }));
  await assertFails(crashRef.update({ sanitizedMessage: "tampered" }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("crashReports").doc("err_001").get());
});

test("Hardened Audit Rules: ownerConfig/main blocks ordinary users and comment/follower avatars reject unsafe URLs", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("ownerConfig").doc("main").set({
      ownerUid: PINNED_OWNER_UID,
      ownerEmail: MAIN_OWNER_EMAIL,
      createdAt: nowDate(),
      updatedAt: nowDate(),
    });
    await db.collection("admins").doc(SEC_ADMIN_UID).set(validAdminRecord(SEC_ADMIN_UID, ["SECURITY_MONITORING"], "active"));
    await db.collection("creatorChannels").doc(ALICE_UID).set(validChannel(ALICE_UID, "Alice Studio"));
    await db.collection("videos").doc("vid_avatar_1").set(validVideo(ALICE_UID, "public"));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const secAdminDb = testEnv.authenticatedContext(SEC_ADMIN_UID, { email_verified: true }).firestore();
  const pinnedOwnerDb = testEnv.authenticatedContext(PINNED_OWNER_UID, {
    email: MAIN_OWNER_EMAIL,
    email_verified: true,
  }).firestore();

  // Regular user cannot read ownerConfig/main (protects ownerEmail PII)
  await assertFails(aliceDb.collection("ownerConfig").doc("main").get());
  await assertSucceeds(secAdminDb.collection("ownerConfig").doc("main").get());
  await assertSucceeds(pinnedOwnerDb.collection("ownerConfig").doc("main").get());

  // Comment authorAvatarUrl must be safe https:// or omitted
  await assertFails(
    bobDb.collection("videos").doc("vid_avatar_1").collection("comments").doc("c_http").set({
      videoId: "vid_avatar_1",
      authorUid: BOB_UID,
      authorName: "Bob",
      authorAvatarUrl: "http://insecure.example.com/a.jpg",
      text: "Nice clip",
      status: "active",
      createdAt: nowDate(),
      updatedAt: nowDate(),
    })
  );
  await assertSucceeds(
    bobDb.collection("videos").doc("vid_avatar_1").collection("comments").doc("c_https").set({
      videoId: "vid_avatar_1",
      authorUid: BOB_UID,
      authorName: "Bob",
      authorAvatarUrl: "https://cdn.example.com/a.jpg",
      text: "Nice clip",
      status: "active",
      createdAt: nowDate(),
      updatedAt: nowDate(),
    })
  );

  // Follower followerAvatarUrl must reject javascript:/http: URLs
  await assertFails(
    bobDb.collection("creatorChannels").doc(ALICE_UID).collection("followers").doc(BOB_UID).set({
      creatorUid: ALICE_UID,
      followerUid: BOB_UID,
      followerName: "Bob",
      followerAvatarUrl: "javascript:alert(1)",
      createdAt: nowDate(),
    })
  );
  await assertSucceeds(
    bobDb.collection("creatorChannels").doc(ALICE_UID).collection("followers").doc(BOB_UID).set({
      creatorUid: ALICE_UID,
      followerUid: BOB_UID,
      followerName: "Bob",
      followerAvatarUrl: "https://cdn.example.com/bob.jpg",
      createdAt: nowDate(),
    })
  );
});

test("Video Editor Publish Rules: allows valid resolution label and rejects oversized resolution string", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validUser(ALICE_UID, "Alice")));

  await assertSucceeds(aliceDb.collection("videos").doc("edited_vid_res_ok").set({
    ...validVideo(ALICE_UID, "public"),
    publicUserId: "alice_ch",
    resolution: "1080p Full HD (1080x1920)",
  }));

  await assertFails(aliceDb.collection("videos").doc("edited_vid_res_bad").set({
    ...validVideo(ALICE_UID, "public"),
    publicUserId: "alice_ch",
    resolution: "X".repeat(65),
  }));
});

test("Streaming Backend Rules: validates structured videoId/userId/optimizedVideoUrl/publicId fields and blocks thumbnail-as-videoUrl", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validUser(ALICE_UID, "Alice")));
  await assertSucceeds(bobDb.collection("users").doc(BOB_UID).set(validUser(BOB_UID, "Bob")));

  // Valid structured streaming video document
  await assertSucceeds(
    aliceDb.collection("videos").doc("stream_vid_ok").set({
      ...validVideo(ALICE_UID, "public"),
      videoId: "stream_vid_ok",
      userId: ALICE_UID,
      publicId: "nova/alice_uid_1/videos/clip_1",
      optimizedVideoUrl: "https://res.cloudinary.com/demo/video/upload/q_auto,f_auto,vc_h264/sample.mp4",
      uploadProvider: "cloudinary",
      uploadIntentId: "web_intent_ok_123",
      duration: 45,
      likes: 0,
      views: 0,
    })
  );

  // Reject spoofed userId mismatching ownerUid
  await assertFails(
    aliceDb.collection("videos").doc("stream_vid_bad_uid").set({
      ...validVideo(ALICE_UID, "public"),
      videoId: "stream_vid_bad_uid",
      userId: BOB_UID,
    })
  );

  // Reject videoUrl accidentally pointing to thumbnailUrl
  await assertFails(
    aliceDb.collection("videos").doc("stream_vid_same_thumb").set({
      ...validVideo(ALICE_UID, "public"),
      videoId: "stream_vid_same_thumb",
      userId: ALICE_UID,
      videoUrl: "https://res.cloudinary.com/demo/video/upload/sample.jpg",
      thumbnailUrl: "https://res.cloudinary.com/demo/video/upload/sample.jpg",
    })
  );

  // Viewer likes & views parity update succeeds on active video
  await assertSucceeds(
    bobDb.collection("videos").doc("stream_vid_ok").update({
      likesCount: 1,
      likes: 1,
      viewsCount: 1,
      views: 1,
    })
  );
});

test("Watch & Feed Schema Rules: validates uid/caption/hlsUrl/width/height/processingStatus and rejects tampered values", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validUser(ALICE_UID, "Alice")));

  await assertSucceeds(
    aliceDb.collection("videos").doc("watch_ready_vid").set({
      ...validVideo(ALICE_UID, "public"),
      videoId: "watch_ready_vid",
      uid: ALICE_UID,
      caption: "Full walkthrough of NOVA streaming watch system.",
      hlsUrl: "https://res.cloudinary.com/demo/video/upload/sp_auto/sample.m3u8",
      width: 1920,
      height: 1080,
      processingStatus: "ready",
    })
  );

  // Reject invalid processingStatus
  await assertFails(
    aliceDb.collection("videos").doc("watch_bad_status").set({
      ...validVideo(ALICE_UID, "public"),
      processingStatus: "hacked",
    })
  );

  // Reject spoofed uid != ownerUid
  await assertFails(
    aliceDb.collection("videos").doc("watch_bad_uid").set({
      ...validVideo(ALICE_UID, "public"),
      uid: BOB_UID,
    })
  );

  // Reject unsafe hlsUrl scheme
  await assertFails(
    aliceDb.collection("videos").doc("watch_bad_hls").set({
      ...validVideo(ALICE_UID, "public"),
      hlsUrl: "javascript:alert(1)",
    })
  );
});



