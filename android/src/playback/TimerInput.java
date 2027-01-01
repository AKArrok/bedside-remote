package local.bedside.remote;

// Empty fields are zero. The computer can advertise a shorter maximum duration.
final class TimerInput {
    static int total(String hours,String minutes,int max){
        if(!hours.matches("[0-9]{0,2}")||!minutes.matches("[0-9]{0,2}"))return -1;
        int h=hours.isEmpty()?0:Integer.parseInt(hours);
        int m=minutes.isEmpty()?0:Integer.parseInt(minutes);
        int total=h*60+m;
        return m<60&&total>=1&&total<=Math.min(max,720)?total:-1;
    }
}
