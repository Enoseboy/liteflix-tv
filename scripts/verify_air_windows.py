#!/usr/bin/env python3
"""Offline cross-check: exercise the exact Java rolling-playlist generator plus
all rotations of both self-authored debug segment pools. FFmpeg sees ENDLIST
only in private finite test copies; these are not online/live-device results."""
import hashlib, json, pathlib, re, shutil, subprocess, tempfile

ROOT=pathlib.Path(__file__).resolve().parents[1]
SOURCES=ROOT/'app/src/debug'
SEGMENTS=SOURCES/'assets/airlab'
GENERATOR=SOURCES/'java/app/liteflix/tv/AirWindow.java'
HARNESS="""package app.liteflix.tv;
import java.nio.file.Files;
import java.nio.file.Path;
public final class MakeWindows {
  public static void main(String[] args) throws Exception {
    for (int c=0;c<2;c++) for(int step=0;step<6;step++){
      AirWindow w=new AirWindow(c);
      Files.write(Path.of("check-"+c+"-"+step+".m3u8"),w.playlist(step*4000L));
    }
  }
}
"""
def run(workdir,*args):
    result=subprocess.run(args,cwd=workdir,capture_output=True,text=True)
    if result.returncode:
        raise AssertionError((args[0],result.returncode,result.stderr[-740:]))
    return result.stdout

def main():
    with tempfile.TemporaryDirectory(prefix='lf-local-air-') as tmp:
        work=pathlib.Path(tmp)
        parts=sorted(SEGMENTS.glob('*.ts'))
        assert len(parts)==12
        assert len(set(hashlib.sha256(p.read_bytes()).digest() for p in parts))==12
        for part in parts:
            assert re.fullmatch(r'[ab]0[0-5]\.ts',part.name)
            assert not part.is_symlink()
            shutil.copy(part,work/part.name)
        (work/'MakeWindows.java').write_text(HARNESS)
        run(work,'javac','--release','17','-d',str(work),str(GENERATOR),'MakeWindows.java')
        run(work,'java','-cp',str(work),'app.liteflix.tv.MakeWindows')
        results=[]
        for c,letter in enumerate('ab'):
            for step in range(6):
                p=work/('check-%d-%d.m3u8'%(c,step))
                original=p.read_text()
                assert '#EXT-X-ENDLIST' not in original
                assert '#EXT-X-MEDIA-SEQUENCE:%d\n'%step in original
                assert len(re.findall(r'^#EXTINF:4\.000000,$',original,re.M))==5
                assert not re.search(r'://|/|\.\.',original)
                assert [s for s in original.splitlines() if not s.startswith('#')]==[
                    '%s0%d.ts'%(letter,(step+i)%6) for i in range(5)]
                p.write_text(original+'#EXT-X-ENDLIST\n')
                # Decode both tracks. The count also catches dropped, repeated or
                # accidentally missing video frames at the discontinuity boundary.
                progress=run(work,'ffmpeg','-nostdin','-nostats','-xerror','-loglevel','error',
                    '-threads','1','-protocol_whitelist','file,crypto','-i',p.name,'-map','0:v:0',
                    '-map','0:a:0','-vsync','0','-progress','pipe:1','-f','null','-')
                assert 'progress=end' in progress
                frames=int(re.findall(r'^frame=\s*(\d+)$',progress,re.M)[-1])
                assert frames==20*(12 if c==0 else 24),(c,step,frames)
                results.append(dict(channel=c+1,sequence=step,frames=frames))
        print(json.dumps(dict(windows=results,distinctParts=12,androidPlayback=False,
            publicChannels=False,network=False,totalFrames=sum(x['frames'] for x in results))))
if __name__=='__main__':main()
