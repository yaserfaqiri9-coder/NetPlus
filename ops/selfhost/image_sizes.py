"""Read public registry manifests without pulling any image layers."""
import json
import re
import sys
import urllib.request
import urllib.error
from urllib.parse import urlencode
import yaml

ACCEPT = ','.join(['application/vnd.oci.image.index.v1+json',
                   'application/vnd.docker.distribution.manifest.list.v2+json',
                   'application/vnd.oci.image.manifest.v1+json',
                   'application/vnd.docker.distribution.manifest.v2+json'])


def manifest(image):
    parts = image.split('/')
    if '.' in parts[0]:
        registry, repository = parts[0], '/'.join(parts[1:])
    else:
        registry, repository = 'registry-1.docker.io', image
    repository, tag = repository.rsplit(':', 1)
    token = None

    def request(reference):
        nonlocal token
        url = f'https://{registry}/v2/{repository}/manifests/{reference}'
        headers = {'Accept': ACCEPT, 'User-Agent': 'NetPlus-image-capacity-audit'}
        if token:
            headers['Authorization'] = 'Bearer ' + token
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=headers), timeout=30) as response:
                return json.load(response)
        except urllib.error.HTTPError as error:
            if error.code != 401 or token:
                raise
            auth = dict(re.findall(r'(\w+)="([^"]*)"', error.headers['WWW-Authenticate']))
            query = urlencode({k: auth[k] for k in ('service', 'scope') if k in auth})
            with urllib.request.urlopen(auth['realm'] + '?' + query, timeout=30) as response:
                reply = json.load(response)
            token = reply.get('token') or reply['access_token']
            return request(reference)
    data = request(tag)
    if 'manifests' in data:
        matches = [item for item in data['manifests'] if item.get('platform', {}).get('architecture') == 'amd64'
                   and item.get('platform', {}).get('os') == 'linux']
        data = request(matches[0]['digest'])
    return data['layers']


if __name__ == '__main__':
    compose = yaml.safe_load(open(sys.argv[1]))
    layers = {}
    for name, service in compose['services'].items():
        if service.get('profiles'):
            continue
        entries = manifest(service['image'])
        for layer in entries:
            layers[layer['digest']] = layer['size']
        print(json.dumps({'service': name, 'image': service['image'],
                          'compressed_bytes': sum(item['size'] for item in entries)}), flush=True)
    print(json.dumps({'unique_compressed_bytes': sum(layers.values()),
                      'note': 'Uncompressed layers and database growth need additional headroom'}))
