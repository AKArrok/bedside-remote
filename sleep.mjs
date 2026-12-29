export const durations=[15,30,45,60,90];
export const maxMinutes=12*60;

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
    if(!entry||entry.outputs!==outputs(zone))return 0;
    return Math.max(0,Math.ceil((entry.until-now)/1000));
  }
  async check(remote,now=Date.now()) {
    for(const [id,entry] of this.entries){
      const zone=remote.zones.find(z=>z.zone_id===id);
      if(!zone||entry.outputs!==outputs(zone)||remote.status!=='ready'){
        this.entries.delete(id);
        continue;
      }
      if(entry.until>now)continue;
      this.entries.delete(id);
      if(now-entry.until<15000&&zone.state==='playing'&&zone.is_pause_allowed){
        try {await remote.control(id,'pause')}
        catch {console.warn('Sleep timer: pause not confirmed')}
      }
    }
  }
}
