// Research-only model; not production behavior or security implementation.
function decide(x) {
  // Research-only decision model, not production parser/ranker.
  if (x.network && (!x.operatorApproved || !x.userOptIn)) return "BLOCK_NETWORK";
  if (x.denied || x.rateLimited) return "STOP_PROVIDER";
  if (x.unsafe || x.invalid || x.unsupported) return "REJECT";
  if (x.identity === "mismatch" || x.episode === "mismatch" || x.language === "mismatch") return "REJECT";
  if (x.staleSession || x.profileLocked) return "DISCARD";
  if (x.identity !== "exact" || x.episode === "unknown" || x.language !== "tr" || x.ambiguous || x.partial || x.encodingAmbiguous) return "REVIEW";
  if (!x.timingVerified || !x.releaseVerified) return "REVIEW";
  if (!x.userAllowsAutoAttach) return "REVIEW";
  return "ELIGIBLE_AUTO_ATTACH";
}
const base={"network":false,"identity":"exact","episode":"exact","language":"tr","releaseVerified":true,"timingVerified":true,"userAllowsAutoAttach":true};
const rows=[
  [
    "exact verified local",
    {},
    "ELIGIBLE_AUTO_ATTACH"
  ],
  [
    "operator unknown",
    {
      "network": true,
      "userOptIn": true
    },
    "BLOCK_NETWORK"
  ],
  [
    "user opt-out",
    {
      "network": true,
      "operatorApproved": true
    },
    "BLOCK_NETWORK"
  ],
  [
    "approved network",
    {
      "network": true,
      "operatorApproved": true,
      "userOptIn": true
    },
    "ELIGIBLE_AUTO_ATTACH"
  ],
  [
    "denial",
    {
      "network": true,
      "operatorApproved": true,
      "userOptIn": true,
      "denied": true
    },
    "STOP_PROVIDER"
  ],
  [
    "rate limit",
    {
      "network": true,
      "operatorApproved": true,
      "userOptIn": true,
      "rateLimited": true
    },
    "STOP_PROVIDER"
  ],
  [
    "wrong film",
    {
      "identity": "mismatch"
    },
    "REJECT"
  ],
  [
    "wrong episode",
    {
      "episode": "mismatch"
    },
    "REJECT"
  ],
  [
    "unknown episode",
    {
      "episode": "unknown"
    },
    "REVIEW"
  ],
  [
    "unknown local title",
    {
      "identity": "unknown"
    },
    "REVIEW"
  ],
  [
    "forced only",
    {
      "partial": true
    },
    "REVIEW"
  ],
  [
    "wrong language",
    {
      "language": "mismatch"
    },
    "REJECT"
  ],
  [
    "uncertain encoding",
    {
      "encodingAmbiguous": true
    },
    "REVIEW"
  ],
  [
    "two candidates",
    {
      "ambiguous": true
    },
    "REVIEW"
  ],
  [
    "FPS only",
    {
      "timingVerified": false
    },
    "REVIEW"
  ],
  [
    "release uncertain",
    {
      "releaseVerified": false
    },
    "REVIEW"
  ],
  [
    "unsafe archive",
    {
      "unsafe": true
    },
    "REJECT"
  ],
  [
    "invalid CRC",
    {
      "invalid": true
    },
    "REJECT"
  ],
  [
    "unsupported RAR",
    {
      "unsupported": true
    },
    "REJECT"
  ],
  [
    "stale playback",
    {
      "staleSession": true
    },
    "DISCARD"
  ],
  [
    "locked profile",
    {
      "profileLocked": true
    },
    "DISCARD"
  ],
  [
    "manual selection mode",
    {
      "userAllowsAutoAttach": false
    },
    "REVIEW"
  ]
];
for (const [name,patch,expected] of rows) {
 const actual=decide({...base,...patch});
 if(actual!==expected) throw new Error(name+": "+actual+" != "+expected);
}
console.log("PASS "+rows.length+" synthetic policy cases (design only)");
