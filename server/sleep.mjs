import {trackKey} from './roon.mjs';

export const durations=[15,30,45,60,90];
export const maxMinutes=12*60;
export const maxTracks=99;
// Build 795 reported the next track at 1s directly after 170/177s.
const earlySwitchSeconds=7;
export function canCount(zone){
  const n=zone.now_playing;
  return ['playing','paused'].includes(zone.state)&&Number.isFinite(n?.length)&&n.length>0&&
    Number.isFinite(n.seek_position)&&n.seek_position>=0&&!!trackKey(zone);
}

function outputs(zone) {
  return JSON.stringify((zone.outputs||[]).map(o=>o.output_id).sort());
}

// The timer lives on the PC. Never transfer it to a new zone or replay a missed pause.
export class SleepTimers {
  entries=new Map();
  set(zone,minutes,now=Date.now()) {
    if(minutes===0)return this.entries.delete(zone.zone_id);
    if(!Number.isInteger(minutes)||minutes<1||minutes>maxMinutes)throw Error('invalid duration');
    this.entries.set(zone.zone_id,{until:now+minutes*60000,outputs:outputs(zone)});
  }
  remaining(zone,now=Date.now()) {
    const entry=this.entries.get(zone.zone_id);
    if(!entry?.until||entry.outputs!==outputs(zone))return 0;
    return Math.max(0,Math.ceil((entry.until-now)/1000));
  }
  setTracks(zone,count,track,now=Date.now()){
    if(!Number.isInteger(count)||count<1||count>maxTracks||!canCount(zone)||track!==trackKey(zone))
      throw Error('invalid track timer');
    this.entries.set(zone.zone_id,{count,outputs:outputs(zone),track,at:now,
      length:zone.now_playing.length,position:zone.now_playing.seek_position,playing:zone.state==='playing'});
  }
  count(zone){
    const entry=this.entries.get(zone.zone_id);
    return entry?.count&&entry.outputs===outputs(zone)?entry.count:0;
  }
  resumed(id,now=Date.now()){
    const e=this.entries.get(id);
    if(e?.count&&!e.playing){e.at=now;e.playing=true;}
  }
  cancelTracks(id){
    if(this.entries.get(id)?.count)this.entries.delete(id);
  }
  interval(){
    for(const e of this.entries.values())if(e.count&&e.playing&&e.length-e.position<=earlySwitchSeconds+1)return 300;
    return 1200;
  }
  // Transport has no atomic stop-at-end. Detect a boundary from consecutive
  // observations. Disarm on discontinuities instead of guessing after a gap.
  advance(zone,e,now){
    const gap=now-e.at;
    if(gap<0||gap>10000||zone.state==='stopped')return 'cancel';
    if(zone.state==='loading')return 'wait';
    // Some 1.8 snapshots omit seek_position while opening the next item.
    // Keep the last observation briefly without treating missing data as zero.
    if(zone.now_playing?.length>0&&zone.now_playing.seek_position==null)return 'wait';
    if(!canCount(zone))return 'cancel';
    const position=zone.now_playing.seek_position;
    const track=trackKey(zone);
    const window=track!==e.track?Math.max(earlySwitchSeconds,gap/1000+5):gap/1000+5;
    const nearEnd=e.playing&&e.length-e.position<=window;
    const wrapped=position<e.position-1&&position<=gap/1000+2;
    if(track!==e.track||wrapped){
      if(!nearEnd||position>gap/1000+2)return 'cancel';
      if(--e.count===0)return 'pause';
    }
    Object.assign(e,{track,position,at:now,length:zone.now_playing.length,playing:zone.state==='playing'});
    return 'wait';
  }
  async check(remote,now=Date.now()) {
    for(const [id,entry] of this.entries){
      const zone=remote.zones.find(z=>z.zone_id===id);
      if(!zone||entry.outputs!==outputs(zone)||remote.status!=='ready'){
        this.entries.delete(id);
        continue;
      }
      if(entry.count){
        const next=this.advance(zone,entry,now);
        if(next==='wait')continue;
        if(next!=='pause'){this.entries.delete(id);continue}
      }else if(entry.until>now)continue;
      this.entries.delete(id);
      if((!entry.until||now-entry.until<15000)&&zone.state==='playing'&&zone.is_pause_allowed){
        try {await remote.control(id,'pause')}
        catch {console.warn('Sleep timer: pause not confirmed')}
      }
    }
  }
}
