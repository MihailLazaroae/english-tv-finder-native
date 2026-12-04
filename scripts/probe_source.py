"""Validate the single curated broadcaster HTTPS endpoint before testing playback."""
import json
import urllib.request
import urllib.parse
from pathlib import Path
url = 'https://live.france24.com/hls/live/2037218/F24_EN_HI_HLS/master_900.m3u8'
with urllib.request.urlopen(url, timeout=30) as response:
    assert urllib.parse.urlparse(response.url).scheme == 'https'
    assert urllib.parse.urlparse(response.url).hostname == 'live.france24.com'
    body = response.read(1024 * 1024).decode()
    assert body.startswith('#EXTM3U')
    assert '#EXT-X-KEY' not in body, 'Protected stream requires separate review'
    result = dict(url=url, final_url=response.url, http_status=response.status,
                  content_type=response.headers.get('Content-Type'), manifest=body,
                  provenance='HTTPS endpoint on broadcaster-owned france24.com domain')
Path('evidence').mkdir(exist_ok=True)
Path('evidence/official-source.json').write_text(json.dumps(result, indent=2))
print(json.dumps({k:v for k,v in result.items() if k != 'manifest'}))
