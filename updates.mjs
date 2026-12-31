import {pathToFileURL} from 'node:url';

const api='https://api.github.com/repos/AKArrok/bedside-remote/releases?per_page=10';
const stable=/^v(0|[1-9]\d{0,5})\.(0|[1-9]\d{0,5})\.(0|[1-9]\d{0,5})$/;

export async function latestWindows(request=fetch) {
  const response=await request(api,{
    headers:{'User-Agent':'Bedside-Remote-Windows','Accept':'application/vnd.github+json'},
    redirect:'error',signal:AbortSignal.timeout(7000)
  });
  if(!response.ok)throw Error('Release lookup failed');
  const releases=await response.json();
  const versions=[];
  for(const release of releases){
    if(release.draft!==false || release.prerelease!==false || !stable.test(release.tag_name))continue;
    const version=release.tag_name.slice(1);
    if(release.assets?.some(a=>a.state==='uploaded' && a.name==='Bedside-Windows-x64-'+version+'.exe'))
      versions.push(version.split('.').map(Number));
  }
  if(!versions.length)throw Error('No stable Windows release');
  versions.sort((a,b)=>b[0]-a[0]||b[1]-a[1]||b[2]-a[2]);
  return versions[0].join('.');
}

if(process.argv[1] && import.meta.url===pathToFileURL(process.argv[1]).href){
  try { console.log(await latestWindows()); }
  catch { process.exitCode=1; }
}
