package app.liteflix.tv.probe;
public final class Media3FrameGateTest {
    private static int count;
    private static void check(long actual,long expected) {
        if(actual!=expected)throw new AssertionError("expected="+expected+" actual="+actual);
        count++;
    }
    public static void main(String[] unused){
        Media3FrameGate gate=new Media3FrameGate();
        check(gate.observe(0,24000),-1);
        gate.transport(true);
        check(gate.observe(100,24000),-1);
        gate.firstFrame();
        check(gate.observe(150,24000),-1);
        check(gate.observe(250,24000),250);
        gate.transport(false);
        check(gate.observe(10250,24000),250);
        gate.discontinuity();
        gate.transport(true);
        check(gate.observe(10300,24000),250);
        gate.firstFrame();
        check(gate.observe(10350,24000),250);
        check(gate.observe(10450,24000),10450);
        check(gate.observe(22000,24000),10450);
        check(gate.observe(22100,35000),10450);
        check(gate.observe(22500,24000),10450);
        check(gate.observe(22600,24000),22600);
        gate.failure();
        check(gate.observe(22700,24000),22600);
        gate.firstFrame();gate.transport(true);check(gate.observe(22900,24000),22600);
        Media3FrameGate b=new Media3FrameGate();
        b.firstFrame();b.transport(true);check(b.observe(0,24000),-1);
        b.release();b.firstFrame();b.transport(true);check(b.observe(100,24000),-1);
        System.out.println("Media3 experiment event contract: "+count+" assertions passed (JVM only)");
    }
}
