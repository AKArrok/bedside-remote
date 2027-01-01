package local.bedside.remote;

public final class LyricClockTest {
    public static void main(String[] args){
        check(11180,LyricClock.at(10000,true,1000,2000));
        check(13180,LyricClock.at(10000,true,1000,4000));
        check(10000,LyricClock.at(10000,false,1000,4000));
        check(2180,LyricClock.at(2000,true,4000,4000));
        check(-1,LyricClock.at(-1,true,1000,4000));
        check(16680,LyricClock.at(10000,true,1000,10000));
    }
    private static void check(long expected,long value){
        if(expected!=value)throw new AssertionError(value);
    }
}
