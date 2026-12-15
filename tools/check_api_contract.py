#!/usr/bin/env python3
"""Run every GraphQL operation shipped in the APK against a live W&B server.

Without arguments it uses the public example project from the W&B documentation and no
credentials. To check a private project (for example a self-hosted installation), set
WANDB_API_KEY and pass --api and --project:

    WANDB_API_KEY=... python3 tools/check_api_contract.py --api https://api.example.com --project team/project

Only the Python standard library is required.
"""
import argparse
import base64
import json
import os
import time
from pathlib import Path
from urllib.error import URLError
from urllib.request import Request, urlopen

QUERIES = Path(__file__).resolve().parents[1] / 'app/src/main/resources/graphql'
FRAGMENTS = {'...RunFields': 'RunFields.fragment.graphql'}


def document(operation):
    text = (QUERIES / f'{operation}.graphql').read_text()
    for marker, name in FRAGMENTS.items():
        if marker in text:
            text += '\n' + (QUERIES / name).read_text()
    return text


class Client:
    def __init__(self, api, key):
        self.endpoint = api.rstrip('/') + '/graphql'
        self.headers = {'Content-Type': 'application/json'}
        if key:
            token = base64.b64encode(f'api:{key}'.encode()).decode()
            self.headers['Authorization'] = f'Basic {token}'

    def query(self, operation, variables):
        body = {'operationName': operation, 'query': document(operation), 'variables': variables}
        req = Request(self.endpoint, json.dumps(body).encode(), headers=self.headers)
        for attempt in range(3):
            try:
                with urlopen(req, timeout=40) as response:
                    result = json.load(response)
                break
            except URLError:
                if attempt == 2:
                    raise
                time.sleep(2)
        if result.get('errors'):
            raise RuntimeError(f'{operation}: {result["errors"]}')
        return result['data']


def unpack(value):
    return json.loads(value) if isinstance(value, str) else value


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('--api', default='https://api.forge.coreweave.com')
    parser.add_argument('--project', default='example-team/sweep-demo', help='entity/project')
    args = parser.parse_args()
    key = os.environ.get('WANDB_API_KEY', '')
    client = Client(args.api, key)
    entity, project = args.project.split('/', 1)
    ref = {'entity': entity, 'project': project}

    if key:
        viewer = client.query('Viewer', {})['viewer']
        print(f'Viewer: {viewer["username"]}')
    models = client.query('Projects', {'entity': entity, 'size': 10})['models']
    print(f'Projects: {len(models["edges"])} entries; hasNextPage={models["pageInfo"]["hasNextPage"]}')
    meta = client.query('Project', ref)['project']
    print(f'Project: {meta["name"]} with {meta["runCount"]} runs')

    summary_keys = ['_runtime']
    runs = client.query('Runs', {**ref, 'size': 3, 'order': '-created_at', 'summaryKeys': summary_keys,
                                 'filters': json.dumps({'state': {'$in': ['finished', 'running', 'crashed', 'failed', 'killed']}})})
    runs = runs['project']['runs']
    if not runs['edges']:
        raise RuntimeError('The project has no visible runs.')
    print(f'Runs: {len(runs["edges"])} on the first page; hasNextPage={runs["pageInfo"]["hasNextPage"]}')
    if runs['pageInfo']['hasNextPage']:
        following = client.query('Runs', {**ref, 'size': 3, 'cursor': runs['pageInfo']['endCursor'], 'summaryKeys': summary_keys})
        if following['project']['runs']['edges'][0]['node']['name'] == runs['edges'][0]['node']['name']:
            raise RuntimeError('The second page did not advance.')

    found_history = False
    for edge in runs['edges']:
        run_ref = {**ref, 'run': edge['node']['name']}
        client.query('Run', {**run_ref, 'summaryKeys': summary_keys})
        detail = client.query('RunDetail', {**run_ref, 'summaryKeys': summary_keys})['project']['run']
        summary = unpack(detail['fullSummary']) or {}
        config = unpack(detail['config']) or {}
        keys = (unpack(client.query('RunKeys', run_ref)['project']['run']['historyKeys']) or {}).get('keys', {})
        print(f'RunDetail: {run_ref["run"]}, {len(config)} config, {len(summary)} summary, {len(keys)} history keys')
        files = client.query('RunFiles', {**run_ref, 'size': 5})['project']['run']['files']['edges']
        names = [f['node']['name'] for f in files]
        urls = client.query('FileUrls', {**run_ref, 'names': names[:2]})['project']['run']['files']['edges']
        print(f'Files: {len(files)} listed, {len(urls)} download URLs')
        events = unpack(client.query('SystemMetrics', {**run_ref, 'samples': 20})['project']['run']['events']) or []
        logs = client.query('Logs', {**run_ref, 'count': 5})['project']['run']['logLines']
        artifacts = client.query('Artifacts', run_ref)['project']['run']
        print(f'System events: {len(events)}; log lines: {len((logs or {}).get("edges", []))}; '
              f'artifacts: {len(artifacts["outputArtifacts"]["edges"])} out / {len(artifacts["inputArtifacts"]["edges"])} in')
        metrics = [k for k, v in summary.items() if not k.startswith(('_', 'system.')) and type(v) in (float, int)][:3]
        if metrics and not found_history:
            specs = [json.dumps({'keys': ['_step', m], 'samples': 40}) for m in metrics]
            buckets = unpack(client.query('History', {**run_ref, 'specs': specs})['project']['run']['sampledHistory'])
            counts = [len(unpack(b) or []) for b in buckets]
            print(f'History: {dict(zip(metrics, counts))}')
            found_history = any(counts)
    if not found_history:
        raise RuntimeError('No numeric history found in the sampled runs.')
    print('All operations succeeded.')


if __name__ == '__main__':
    main()
