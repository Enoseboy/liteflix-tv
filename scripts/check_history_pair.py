#!/usr/bin/env python3
"""Compare independent LiteFlix TV debug observations; no adb or device writes.

Use raw, unedited 'am instrument -w' output: first one motion probe and
then one read-only 'home' in a fresh process. For hold, the observer must
also independently verify an actual stop before the second invocation.
Output intentionally never echoes paths, PIDs, credentials or raw messages.
"""
from argparse import ArgumentParser
from hashlib import sha256
from pathlib import Path
import json
import re

LIMIT=131072
FIELDS=re.compile(r"INSTRUMENTATION_(RESULT|STATUS): ([A-Za-z][a-zA-Z0-9]+)=(.*)")
CODES=re.compile(r"INSTRUMENTATION_(CODE|STATUS_CODE): (-?\d+)")
POLICIES={
    "player1":("remote-pause-then-instrumentation-finish","pausedAtExit"),
    "player2":("instrumentation-finish",None),
    "recovery":("remote-pause-then-instrumentation-finish","sourceResumed"),
    "presentation":("remote-pause-then-instrumentation-finish","pausedAtExit"),
    "seek":("remote-pause-then-instrumentation-finish","realMotionAfterSeek"),
    "switch":("remote-back-destroyed","activityDestroyed"),
}


class BadProbe(ValueError):
    pass


def require(condition,reason):
    if not condition:
        raise BadProbe(reason)


def decode(raw,kind,after_retry=False):
    require(isinstance(raw,bytes) and 0<len(raw)<=LIMIT,"empty or oversized input")
    result={}
    code=None
    for line in raw.decode("utf-8",errors="replace").splitlines():
        field=FIELDS.fullmatch(line)
        if field and field[1]==kind:
            key=field[2]
            require(code is None and key not in result,"duplicate or late field")
            result[key]=field[3]
            continue
        match=CODES.fullmatch(line)
        if match and match[1]==("CODE" if kind=="RESULT" else "STATUS_CODE"):
            require(code is None,"ambiguous status")
            code=match[2]
    expected="41" if kind=="STATUS" else ("0" if after_retry else "-1")
    require(code==expected,"missing or unexpected result code")
    return result


def integer(obj,key):
    value=obj.get(key,"")
    require(re.fullmatch(r"[1-9][0-9]{0,17}",value),"missing or invalid positive value")
    return int(value)


def boolean(obj,key):
    require(obj.get(key) in ("true","false"),"missing or invalid boolean")
    return obj[key]=="true"


def presentation(event):
    # Local authored VTT: 12 cues, each four seconds apart, 100-ms gaps.
    # Both observations must match the current Media3 cue and media position.
    require(all(boolean(event,k) for k in (
        "selectedZh","subtitleViewLaidOut","trackUnselected","cuesCleared","reselectedZh",
        "samePresentationPlayer","presentationObserved")),"incomplete presentation")
    require(not boolean(event,"pixelsCompared") and not boolean(event,"speedRatioTimed"),
            "unsupported presentation claim")
    require(event.get("rateTrace")=="100-125-150-200-75-100" and
            event.get("resizeTrace")=="fit-zoom-fill-fit" and
            integer(event,"playingRatePercent")==125,"missing resize/rate observation")
    for k in ("cueBefore","cueAfter"):
        ms=integer(event,k+"Ms")
        require(ms<48000 and ms%4000<3900 and integer(event,k)==1+ms//4000,
                "cue does not match the timed text")
    origin=integer(event,"presentationPauseMs")
    require(integer(event,"cueBeforeMs")<=origin and origin+300<=integer(event,"cueAfterMs"),
            "no measured progress after re-enabling text")


def compare(raw,stored,hold=False,after_retry=False):
    event=decode(raw,"STATUS" if hold else "RESULT",after_retry)
    home=decode(stored,"RESULT")
    require(home.get("mode")=="home" and boolean(home,"readOnly") and "failure" not in home,"read-only probe required")
    start=integer(event,"firstMs")
    end=integer(event,"laterMs")
    require(end-start>=1500,"insufficient media progression")
    if hold:
        require(event.get("marker")=="lf-signal-b-paused","wrong pending event")
        require(b"INSTRUMENTATION_CODE: -1" not in raw and b"no-external-stop" not in raw,
                "pending observer ended without an external stop")
        require(boolean(event,"afterRetry")==after_retry,"wrong startup cohort")
        mode="hold"
        pos=integer(event,"positionMs")
        revision=integer(event,"revisionMs")
        done=boolean(event,"completed")
    else:
        mode=event.get("mode")
        require(mode in POLICIES,"unrecognized probe")
        if after_retry:
            require(event.get("failure")=="initial-playback-failed" and integer(event,"manualRetries")>0
                    and boolean(event,"motionAfterRetry") and boolean(event,"rowObservedAfterRetry"),
                    "no complete post-retry observation")
        else:
            require("failure" not in event and event.get("motionAfterRetry","false")=="false"
                    and event.get("manualRetries","0")=="0","unrecognized or failed probe")
        policy,flag=POLICIES[mode]
        require(event.get("exitPolicy")==policy and not boolean(event,"diskReadBack"),"wrong exit or readback policy")
        if flag:
            require(boolean(event,flag),"probe condition missing")
        if mode=="presentation":
            presentation(event)
        if mode=="switch":
            require(boolean(event,"switchConfirmed"),"line switch not proved")
        if mode in ("seek","recovery"):
            require(boolean(event,"sameRoute") and boolean(event,"pausedAtExit"),"different route or pause not confirmed")
        if mode=="recovery":
            require(boolean(event,"restoredWhilePaused") and boolean(event,"noProgressWhileLost")
                    and boolean(event,"simulatedTransport") and not boolean(event,"networkChannel"),
                    "local interruption conditions not met")
        pos=integer(event,"finalPositionMs")
        revision=integer(event,"finalRevisionMs")
        done=boolean(event,"exitComplete")
    episode="episode1" if mode in ("player1","presentation") else "episode2"
    value=integer(home,episode+"Ms")
    date=integer(home,episode+"RevisionMs")
    state=boolean(home,episode+"Complete")
    return {
        "mode":mode,"afterRetry":after_retry,"provesFirstPlayback":False,
        "probeSha256":sha256(raw).hexdigest(),"readbackSha256":sha256(stored).hexdigest(),
        "episode":episode,"checkpointMs":pos,"storedMs":value,"deltaMs":value-pos,
        "samePosition":value==pos,"sameCompletion":done==state,"sameRevision":revision==date,
        "exactRowMatch":(pos,revision,done)==(value,date,state),
        "requiresExternalProcessEvidence":True,"externalStopMustBeVerified":hold,
    }


def read(path):
    with path.open("rb") as f:
        return f.read(LIMIT+1)


def main():
    parser=ArgumentParser(description=__doc__)
    parser.add_argument("probe",type=Path)
    parser.add_argument("home",type=Path)
    parser.add_argument("--hold",action="store_true",help="inspect status 41 only; does not verify or perform a stop")
    parser.add_argument("--after-retry",action="store_true",
                        help="read a separately labeled late checkpoint; never return first-pass success")
    args=parser.parse_args()
    try:
        outcome=compare(read(args.probe),read(args.home),args.hold,args.after_retry)
    except (OSError,BadProbe) as error:
        print(json.dumps({"unverified":str(error) if isinstance(error,BadProbe) else "cannot read logs"}))
        return 2
    print(json.dumps(outcome,sort_keys=True))
    if not outcome["exactRowMatch"]:return 1
    return 3 if args.after_retry else 0


if __name__=="__main__":
    raise SystemExit(main())
