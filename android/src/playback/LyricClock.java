package local.bedside.remote;

final class LyricClock {
    static long at(long position,boolean playing,long sampledAt,long now){
        if(!playing||position<0)return position;
        // Start the scroll just before the line so it settles on the beat.
        return position+Math.min(6500,Math.max(0,now-sampledAt))+180;
    }
}
