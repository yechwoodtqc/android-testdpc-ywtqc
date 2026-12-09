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
