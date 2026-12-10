/**
 * TestDPC Requests approval service.
 * Deploy as a Web App, execute as the script owner, accessible to anyone.
 * Script Properties: ADMIN_EMAIL and API_KEY (random 32+ character value).
 */
var STORE_PREFIX = "REQ_";
var REQUEST_TTL_MS = 24 * 60 * 60 * 1000;
var CODE_TTL_MS = 15 * 60 * 1000;
var MAX_ATTEMPTS = 5;
var MAX_BODY_LENGTH = 12000;
var MAX_PAYLOAD_LENGTH = 6500;
var MAX_ACTIVE_REQUESTS = 35;
var TERMINAL_RETENTION_MS = 60 * 60 * 1000;

function doPost(e) {
  try {
    var body = e && e.postData && e.postData.contents;
    if (!body || body.length > MAX_BODY_LENGTH) return json_({ok:false,error:"invalid_request"});
    var input = JSON.parse(body);
    var props = PropertiesService.getScriptProperties();
    var apiKey = String(props.getProperty("API_KEY") || "");
    if (apiKey.length < 32 || !constantTimeEquals_(String(input.apiKey || ""), apiKey)) {
      return json_({ok:false,error:"unauthorized"});
    }
    if (input.action === "submit") return submit_(input, props);
    if (input.action === "verify") return verify_(input, props);
    return json_({ok:false,error:"unknown_action"});
  } catch (err) {
    console.error(err);
    return json_({ok:false,error:"server_error"});
  }
}

function submit_(input, props) {
  var admin = String(props.getProperty("ADMIN_EMAIL") || "").trim();
  if (!admin || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(admin)) {
    return json_({ok:false,error:"admin_email_not_configured"});
  }
  var requestedAdmin = String(input.adminEmail || "").trim().toLowerCase();
  if (!requestedAdmin || requestedAdmin !== admin.toLowerCase()) {
    return json_({ok:false,error:"admin_email_mismatch"});
  }
  var payload = input.payload;
  if (!payload || typeof payload !== "object" || Array.isArray(payload)) {
    return json_({ok:false,error:"invalid_payload"});
  }
  var canonical = JSON.stringify(payload);
  if (canonical.length > MAX_PAYLOAD_LENGTH) return json_({ok:false,error:"payload_too_large"});
  var allowedDurations = ["Until manually changed","1 hour","6 hours","12 hours","1 day","3 days","7 days","30 days"];
  if (allowedDurations.indexOf(String(payload.duration || "")) < 0) {
    return json_({ok:false,error:"unsupported_duration"});
  }
  if (!Array.isArray(payload.apps) || !Array.isArray(payload.restrictions)
      || payload.apps.length > 30 || payload.restrictions.length > 50) {
    return json_({ok:false,error:"invalid_payload"});
  }
  var seenApps = {};
  for (var ai = 0; ai < payload.apps.length; ai++) {
    var app = payload.apps[ai] || {};
    var pkg = String(app.packageName || "");
    if (!/^[A-Za-z0-9_]+(\.[A-Za-z0-9_]+)+$/.test(pkg)
        || pkg === "com.afwsamples.testdpc"
        || ["Hide","Unhide","Suspend","Unsuspend"].indexOf(String(app.action || "")) < 0
        || String(app.label || "").length > 120 || seenApps[pkg]) {
      return json_({ok:false,error:"invalid_app_action"});
    }
    seenApps[pkg] = true;
  }
  var seenRestrictions = {};
  for (var ri = 0; ri < payload.restrictions.length; ri++) {
    var restriction = payload.restrictions[ri] || {};
    var restrictionKey = String(restriction.key || "");
    if (!/^[a-z0-9_]{1,128}$/.test(restrictionKey)
        || typeof restriction.enabled !== "boolean" || seenRestrictions[restrictionKey]) {
      return json_({ok:false,error:"invalid_restriction"});
    }
    seenRestrictions[restrictionKey] = true;
  }
  if (payload.vpn && (typeof payload.vpn !== "object" || Array.isArray(payload.vpn)
      || ["Enable Always-on VPN","Disable Always-on VPN"].indexOf(
          String(payload.vpn.action || "")) < 0)) {
    return json_({ok:false,error:"invalid_vpn_action"});
  }
  if (payload.vpn && payload.vpn.action === "Enable Always-on VPN"
      && !/^[A-Za-z0-9_]+(\.[A-Za-z0-9_]+)+$/.test(String(payload.vpn.packageName || ""))) {
    return json_({ok:false,error:"invalid_vpn_package"});
  }

  var now = Date.now();
  var lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    prune_();
    var existing = props.getProperties();
    var activeRequests = 0;
    Object.keys(existing).forEach(function(key) {
      if (key.indexOf(STORE_PREFIX) !== 0) return;
      try {
        var item = JSON.parse(existing[key]);
        if ((item.status === "pending" && now <= Number(item.expiresAt || 0))
            || (item.status === "approved" && now <= Number(item.codeExpiresAt || 0))) activeRequests++;
      } catch (ignored) {}
    });
    if (activeRequests >= MAX_ACTIVE_REQUESTS)
      return json_({ok:false,error:"approval_queue_full"});
    var count = Number(props.getProperty("SUBMITS_LAST_HOUR") || 0);
    var windowStart = Number(props.getProperty("SUBMITS_WINDOW_START") || 0);
    if (now - windowStart > 60 * 60 * 1000) { windowStart = now; count = 0; }
    if (count >= 20) return json_({ok:false,error:"rate_limited"});
    props.setProperty("SUBMITS_WINDOW_START", String(windowStart));
    props.setProperty("SUBMITS_LAST_HOUR", String(count + 1));

    var id = Utilities.getUuid().replace(/-/g, "");
    var adminToken = Utilities.getUuid() + Utilities.getUuid();
    var hash = sha256_(canonical);
    var record = {
      id:id, status:"pending", createdAt:now, expiresAt:now + REQUEST_TTL_MS,
      payload:payload, payloadHash:hash, adminToken:adminToken, attempts:0
    };
    props.setProperty(STORE_PREFIX + id, JSON.stringify(record));
    var url = ScriptApp.getService().getUrl();
    var approveUrl = url + "?action=approve&id=" + encodeURIComponent(id)
      + "&token=" + encodeURIComponent(adminToken);
    var rejectUrl = url + "?action=reject&id=" + encodeURIComponent(id)
      + "&token=" + encodeURIComponent(adminToken);
    var summary = summarize_(payload);
    try {
      MailApp.sendEmail({
        to:admin,
        subject:"TestDPC change request " + id.substring(0,8),
        body:"A TestDPC user requested these changes:\n\n" + summary
          + "\n\nReview: " + approveUrl + "\nReject: " + rejectUrl
          + "\n\nThe request expires in 24 hours. Approval creates a one-time code.",
        htmlBody:"<h2>TestDPC change request</h2><pre>" + escapeHtml_(summary)
          + "</pre><p><a href=\"" + escapeHtml_(approveUrl) + "\">Review and approve</a></p>"
          + "<p><a href=\"" + escapeHtml_(rejectUrl) + "\">Reject</a></p>"
          + "<p>Expires in 24 hours. Approval creates a one-time code for the user.</p>"
      });
    } catch (mailError) {
      record.status = "mail_failed"; record.adminToken = ""; record.terminalAt = Date.now(); save_(record);
      return json_({ok:false,error:"email_delivery_failed"});
    }
    return json_({ok:true,requestId:id,payloadHash:hash,status:"pending"});
  } finally {
    lock.releaseLock();
  }
}

function verify_(input, props) {
  var id = String(input.requestId || "");
  var lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    var record = load_(id);
    if (!record || record.status !== "approved") return json_({ok:false,error:"not_approved"});
    if (Date.now() > record.codeExpiresAt) {
      record.status = "expired"; record.terminalAt = Date.now(); save_(record);
      return json_({ok:false,error:"code_expired"});
    }
    if (record.attempts >= MAX_ATTEMPTS) return json_({ok:false,error:"too_many_attempts"});
    if (!constantTimeEquals_(String(input.payloadHash || ""), record.payloadHash)) {
      record.attempts++; save_(record);
      return json_({ok:false,error:"request_mismatch"});
    }
    var supplied = String(input.code || "").replace(/\s/g, "");
    var expected = hmac_(supplied + ":" + id, String(props.getProperty("API_KEY") || ""));
    if (!/^\d{8}$/.test(supplied) || !constantTimeEquals_(expected, record.codeHash)) {
      record.attempts++;
      if (record.attempts >= MAX_ATTEMPTS) {
        record.status = "locked"; record.terminalAt = Date.now();
      }
      save_(record);
      return json_({ok:false,error:"invalid_code",attemptsRemaining:Math.max(0,MAX_ATTEMPTS-record.attempts)});
    }
    record.status = "consumed";
    record.consumedAt = Date.now();
    record.terminalAt = record.consumedAt;
    record.adminToken = "";
    record.codeHash = "";
    save_(record);
    return json_({ok:true,requestId:id,payloadHash:record.payloadHash,approvedPayload:record.payload});
  } finally {
    lock.releaseLock();
  }
}

function doGet(e) {
  var p = e && e.parameter || {};
  if (p.action === "confirm") return confirmDecision_(p);
  if (p.action !== "approve" && p.action !== "reject") {
    return HtmlService.createHtmlOutput("TestDPC Requests approval service is running.");
  }
  var record = load_(p.id);
  if (!record || !constantTimeEquals_(String(p.token || ""), record.adminToken)) {
    return HtmlService.createHtmlOutput("This approval link is invalid or expired.");
  }
  if (record.status !== "pending") return HtmlService.createHtmlOutput("This request has already been processed.");
  var decision = p.action === "approve" ? "approve" : "reject";
  var confirm = ScriptApp.getService().getUrl() + "?action=confirm&id=" + encodeURIComponent(p.id)
    + "&token=" + encodeURIComponent(p.token) + "&decision=" + decision;
  return HtmlService.createHtmlOutput('<!doctype html><meta name="viewport" content="width=device-width">'
    + '<h2>TestDPC request</h2><p>Confirm ' + decision + ' for request '
    + escapeHtml_(p.id.substring(0,8)) + '?</p><p><a href="' + escapeHtml_(confirm)
    + '">Confirm ' + decision + '</a></p>');
}

function confirmDecision_(p) {
  var lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    var record = load_(p.id);
    if (!record || !constantTimeEquals_(String(p.token || ""), record.adminToken)
        || record.status !== "pending") {
      return HtmlService.createHtmlOutput("This request is invalid, expired, or already processed.");
    }
    if (Date.now() > record.expiresAt) {
      record.status = "expired"; record.terminalAt = Date.now(); save_(record);
      return HtmlService.createHtmlOutput("This request has expired.");
    }
    if (p.decision === "reject") {
      record.status = "rejected"; record.adminToken = ""; record.terminalAt = Date.now(); save_(record);
      MailApp.sendEmail(String(PropertiesService.getScriptProperties().getProperty("ADMIN_EMAIL")),
        "TestDPC request rejected", "Request " + record.id + " was rejected. No changes were applied.");
      return HtmlService.createHtmlOutput("Request rejected. No changes were applied.");
    }
    if (p.decision !== "approve") return HtmlService.createHtmlOutput("Invalid decision.");
    var code = randomCode_();
    record.status = "approved";
    record.approvedAt = Date.now();
    record.codeExpiresAt = Date.now() + CODE_TTL_MS;
    record.codeHash = hmac_(code + ":" + record.id,
      String(PropertiesService.getScriptProperties().getProperty("API_KEY") || ""));
    record.attempts = 0;
    record.adminToken = "";
    save_(record);
    try {
      MailApp.sendEmail({
        to:String(PropertiesService.getScriptProperties().getProperty("ADMIN_EMAIL")),
        subject:"TestDPC verification code for request " + record.id.substring(0,8),
        body:"The request was approved. Give this 8-digit code to the user who submitted it:\n\n"
          + code + "\n\nThe code expires in 15 minutes, works once, and is tied to the exact request."
      });
    } catch (mailError) {
      record.status = "code_delivery_failed";
      record.codeHash = "";
      record.codeExpiresAt = 0;
      record.terminalAt = Date.now();
      save_(record);
      return HtmlService.createHtmlOutput("The approval was recorded, but code delivery failed. The request has been invalidated; submit a new request after email delivery is restored.");
    }
    return HtmlService.createHtmlOutput("Approved. A one-time verification code was emailed to the administrator. Give that code to the requesting user.");
  } finally {
    lock.releaseLock();
  }
}

function randomCode_() {
  // Use UUID entropy rather than Math.random; rejection-sample to avoid modulo bias.
  var alphabet = "0123456789";
  var out = "";
  while (out.length < 8) {
    var hex = Utilities.getUuid().replace(/-/g, "");
    for (var i = 0; i < hex.length && out.length < 8; i++) {
      var value = parseInt(hex.charAt(i), 16);
      if (value < 10) out += alphabet.charAt(value);
    }
  }
  return out;
}

// Run once from the editor to create a high-entropy API key for Script Properties.
function generateApiKey() {
  var alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
  var out = "";
  while (out.length < 64) {
    var hex = Utilities.getUuid().replace(/-/g, "");
    for (var i = 0; i < hex.length && out.length < 64; i++) {
      var value = parseInt(hex.charAt(i), 16);
      if (value < 4) out += alphabet.charAt(value * 16 + parseInt(hex.charAt((i + 1) % hex.length), 16));
    }
  }
  Logger.log(out);
}
function summarize_(payload) {
  var out = [];
  payload.apps.forEach(function(a) {
    out.push("App " + String(a.label || a.packageName || "unknown") + " ("
      + String(a.packageName || "") + "): " + String(a.action || ""));
  });
  payload.restrictions.forEach(function(r) {
    out.push("Restriction " + String(r.key || "") + ": " + (r.enabled ? "ON (block)" : "OFF (allow)"));
  });
  if (payload.vpn) out.push("VPN: " + String(payload.vpn.action || "")
    + (payload.vpn.packageName ? " (" + String(payload.vpn.packageName) + ")" : ""));
  out.push("Duration: " + String(payload.duration || "Until manually changed"));
  return out.join("\n") || "No changes specified.";
}
function load_(id) {
  if (!/^[a-f0-9]{32}$/.test(String(id || ""))) return null;
  var value = PropertiesService.getScriptProperties().getProperty(STORE_PREFIX + id);
  if (!value) return null;
  try { return JSON.parse(value); } catch (e) { return null; }
}
function save_(record) {
  PropertiesService.getScriptProperties().setProperty(STORE_PREFIX + record.id, JSON.stringify(record));
}
function prune_() {
  var props = PropertiesService.getScriptProperties();
  var all = props.getProperties(), now = Date.now();
  Object.keys(all).forEach(function(k) {
    if (k.indexOf(STORE_PREFIX) !== 0) return;
    try {
      var r = JSON.parse(all[k]);
      var status = String(r.status || "");
      var terminalAt = Number(r.terminalAt || 0);
      var pendingExpired = status === "pending" && now > Number(r.expiresAt || 0);
      var codeExpired = status === "approved" && now > Number(r.codeExpiresAt || 0);
      var terminalOld = terminalAt > 0 && now - terminalAt > TERMINAL_RETENTION_MS;
      var legacyOld = !terminalAt && now > Number(r.expiresAt || 0) + 24 * 60 * 60 * 1000;
      if (pendingExpired || codeExpired || terminalOld || legacyOld) props.deleteProperty(k);
    } catch (e) { props.deleteProperty(k); }
  });
}
function sha256_(s) {
  return Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, s, Utilities.Charset.UTF_8)
    .map(function(b){return ("0" + ((b + 256) % 256).toString(16)).slice(-2);}).join("");
}
function hmac_(s, key) {
  return Utilities.computeHmacSha256Signature(s, key).map(function(b) {
    return ("0" + ((b + 256) % 256).toString(16)).slice(-2);
  }).join("");
}
function constantTimeEquals_(a,b) {
  if (a.length !== b.length) return false;
  var diff = 0; for (var i=0;i<a.length;i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}
function json_(value) {
  return ContentService.createTextOutput(JSON.stringify(value))
    .setMimeType(ContentService.MimeType.JSON);
}
function escapeHtml_(s) {
  return String(s).replace(/&/g,"&amp;").replace(/</g,"&lt;")
    .replace(/>/g,"&gt;").replace(/"/g,"&quot;").replace(/'/g,"&#39;");
}
