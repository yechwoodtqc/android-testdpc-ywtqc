/**
 * TestDPC Requests approval service.
 * Deploy as a Web App, execute as the script owner, accessible to anyone.
 * Configure Script Properties: ADMIN_EMAIL and API_KEY (random 32+ character value).
 * Never put the API key in a public repository or email.
 */
var STORE_PREFIX = "REQ_";
var REQUEST_TTL_MS = 24 * 60 * 60 * 1000;
var CODE_TTL_MS = 15 * 60 * 1000;
var MAX_ATTEMPTS = 5;
var MAX_BODY_LENGTH = 12000;

function doPost(e) {
  try {
    var body = e && e.postData && e.postData.contents;
    if (!body || body.length > MAX_BODY_LENGTH) return json_({ok:false,error:"invalid_request"});
    var input = JSON.parse(body);
    var props = PropertiesService.getScriptProperties();
    if (!constantTimeEquals_(String(input.apiKey || ""), String(props.getProperty("API_KEY") || ""))) {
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

function doGet(e) {
  var p = e && e.parameter || {};
  if (p.action !== "approve" && p.action !== "reject") {
    return HtmlService.createHtmlOutput("TestDPC Requests approval service is running.");
  }
  var record = load_(p.id);
  if (!record || !constantTimeEquals_(String(p.token || ""), record.adminToken)) {
    return HtmlService.createHtmlOutput("This approval link is invalid or expired.");
  }
  if (record.status !== "pending") {
    return HtmlService.createHtmlOutput("This request has already been processed.");
  }
  var decision = p.action === "approve" ? "approve" : "reject";
  var base = ScriptApp.getService().getUrl();
  var yes = base + "?action=confirm&id=" + encodeURIComponent(p.id)
      + "&token=" + encodeURIComponent(p.token) + "&decision=approve";
  var no = base + "?action=confirm&id=" + encodeURIComponent(p.id)
      + "&token=" + encodeURIComponent(p.token) + "&decision=reject";
  var html = '<!doctype html><meta name="viewport" content="width=device-width">'
    + '<h2>TestDPC request</h2><p>Review the requested changes in the email before deciding.</p>'
    + '<p><a href="' + escapeHtml_(yes) + '">Confirm approval</a></p>'
    + '<p><a href="' + escapeHtml_(no) + '">Reject request</a></p>';
  if (p.action === "reject") html = '<!doctype html><meta name="viewport" content="width=device-width">'
    + '<h2>Reject this request?</h2><p><a href="' + escapeHtml_(no) + '">Confirm rejection</a></p>';
  return HtmlService.createHtmlOutput(html);
}

function doGetConfirm_(e) {
  // Kept separate for clarity; doGet dispatches confirmation below via action=confirm.
}

function submit_(input, props) {
  var admin = String(props.getProperty("ADMIN_EMAIL") || "").trim();
  if (!admin || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(admin)) {
    return json_({ok:false,error:"admin_email_not_configured"});
  }
  var payload = input.payload;
  if (!payload || typeof payload !== "object" || Array.isArray(payload)) {
    return json_({ok:false,error:"invalid_payload"});
  }
  var canonical = JSON.stringify(payload);
  if (canonical.length > 8000) return json_({ok:false,error:"payload_too_large"});
  var now = Date.now();
  var lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    prune_();
    var count = Number(props.getProperty("SUBMITS_LAST_HOUR") || 0);
    var windowStart = Number(props.getProperty("SUBMITS_WINDOW_START") || 0);
    if (now - windowStart > 60 * 60 * 1000) {
      windowStart = now; count = 0;
    }
    if (count >= 20) return json_({ok:false,error:"rate_limited"});
    props.setProperty("SUBMITS_WINDOW_START", String(windowStart));
    props.setProperty("SUBMITS_LAST_HOUR", String(count + 1));

    var id = Utilities.getUuid().replace(/-/g, "");
    var adminToken = Utilities.getUuid() + Utilities.getUuid();
    var hash = sha256_(canonical);
    var record = {
      id:id, status:"pending", createdAt:now, expiresAt:now + REQUEST_TTL_MS,
      payload:payload, canonical:canonical, payloadHash:hash,
      adminToken:adminToken, attempts:0
    };
    props.setProperty(STORE_PREFIX + id, JSON.stringify(record));
    var url = ScriptApp.getService().getUrl();
    var approveUrl = url + "?action=approve&id=" + encodeURIComponent(id)
      + "&token=" + encodeURIComponent(adminToken);
    var rejectUrl = url + "?action=reject&id=" + encodeURIComponent(id)
      + "&token=" + encodeURIComponent(adminToken);
    var summary = summarize_(payload);
    MailApp.sendEmail({
      to:admin,
      subject:"TestDPC change request " + id.substring(0,8),
      body:"A TestDPC user requested these changes:\n\n" + summary
        + "\n\nReview: " + approveUrl + "\nReject: " + rejectUrl
        + "\n\nThe request expires in 24 hours. Approving it creates a one-time code that must be relayed to the device user.",
      htmlBody:"<h2>TestDPC change request</h2><pre>" + escapeHtml_(summary)
        + "</pre><p><a href=\"" + escapeHtml_(approveUrl) + "\">Review and approve</a></p>"
        + "<p><a href=\"" + escapeHtml_(rejectUrl) + "\">Reject</a></p>"
        + "<p>Expires in 24 hours. Approval creates a one-time code for the user.</p>"
    });
    return json_({ok:true,requestId:id,payloadHash:hash,status:"pending"});
  } finally {
    lock.releaseLock();
  }
}

function verify_(input, props) {
  var id = String(input.requestId || "");
  var record = load_(id);
  if (!record) return json_({ok:false,error:"request_not_found"});
  var lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    record = load_(id);
    if (!record || record.status !== "approved") return json_({ok:false,error:"not_approved"});
    if (Date.now() > record.codeExpiresAt) {
      record.status = "expired";
      save_(record);
      return json_({ok:false,error:"code_expired"});
    }
    if (record.attempts >= MAX_ATTEMPTS) return json_({ok:false,error:"too_many_attempts"});
    if (!constantTimeEquals_(String(input.payloadHash || ""), record.payloadHash)) {
      record.attempts++;
      save_(record);
      return json_({ok:false,error:"request_mismatch"});
    }
    var supplied = String(input.code || "").replace(/\s/g, "");
    var expected = hmac_(supplied + ":" + id, String(props.getProperty("API_KEY") || ""));
    if (!/^\d{8}$/.test(supplied) || !constantTimeEquals_(expected, record.codeHash)) {
      record.attempts++;
      if (record.attempts >= MAX_ATTEMPTS) record.status = "locked";
      save_(record);
      return json_({ok:false,error:"invalid_code",attemptsRemaining:Math.max(0,MAX_ATTEMPTS-record.attempts)});
    }
    // Consume before returning the approved payload: replay is not possible.
    record.status = "consumed";
    record.consumedAt = Date.now();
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
  var base = ScriptApp.getService().getUrl();
  var confirm = base + "?action=confirm&id=" + encodeURIComponent(p.id)
    + "&token=" + encodeURIComponent(p.token) + "&decision=" + decision;
  return HtmlService.createHtmlOutput('<!doctype html><meta name="viewport" content="width=device-width">'
    + '<h2>TestDPC request</h2><p>Confirm ' + decision + ' for request ' + escapeHtml_(p.id.substring(0,8)) + '?</p>'
    + '<p><a href="' + escapeHtml_(confirm) + '">Confirm ' + decision + '</a></p>');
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
      record.status = "expired"; save_(record);
      return HtmlService.createHtmlOutput("This request has expired.");
    }
    if (p.decision === "reject") {
      record.status = "rejected"; record.adminToken = ""; save_(record);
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
    MailApp.sendEmail({
      to:String(PropertiesService.getScriptProperties().getProperty("ADMIN_EMAIL")),
      subject:"TestDPC verification code for request " + record.id.substring(0,8),
      body:"The request was approved. Give this 8-digit code to the user who submitted it:\n\n"
        + code + "\n\nThe code expires in 15 minutes, works once, and is tied to the exact request. Do not forward it to anyone else."
    });
    return HtmlService.createHtmlOutput("Approved. A one-time verification code was emailed to the administrator. Give that code to the requesting user.");
  } finally {
    lock.releaseLock();
  }
}

function randomCode_() {
  var hex = Utilities.getUuid().replace(/-/g, "").substring(0, 12);
  return ("00000000" + (parseInt(hex.substring(0,8),16) % 100000000)).slice(-8);
}
function summarize_(payload) {
  var out = [];
  if (payload.apps && payload.apps.length) payload.apps.forEach(function(a) {
    out.push("App " + String(a.label || a.packageName || "unknown") + " (" + String(a.packageName || "") + "): " + String(a.action || ""));
  });
  if (payload.restrictions && payload.restrictions.length) payload.restrictions.forEach(function(r) {
    out.push("Restriction " + String(r.key || "") + ": " + (r.enabled ? "ON (block)" : "OFF (allow)"));
  });
  if (payload.vpn) out.push("VPN: " + String(payload.vpn.action || ""));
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
      if (now > Number(r.expiresAt || 0) + 24 * 60 * 60 * 1000) props.deleteProperty(k);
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
