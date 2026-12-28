"""Authenticated, cached, read-only Tencent Cloud subscription status. Python 3.8+."""
import concurrent.futures
import copy
import datetime as dt
import hashlib
import hmac
import json
import math
import os
import threading
import time
import urllib.error
import urllib.request
from pathlib import Path

CST = dt.timezone(dt.timedelta(hours=8))
UTC = dt.timezone.utc
REFRESH_SECONDS = 300


class ProviderError(Exception):
    def __init__(self, code):
        self.code = code
        super().__init__(code)


def parse_time(value):
    """Tencent ISO-Z times are UTC; console ASR wall times are Asia/Shanghai."""
    if not isinstance(value, str) or not value.strip():
        return None
    try:
        parsed = dt.datetime.fromisoformat(value.strip().replace('Z', '+00:00'))
        if parsed.tzinfo is None:
            parsed = parsed.replace(tzinfo=CST)
        if parsed.year < 2000:
            return None
        return parsed.astimezone(UTC)
    except ValueError:
        return None


def iso(value):
    return value.astimezone(CST).isoformat(timespec='seconds') if value else None


def finite(value):
    try:
        value = float(value)
        return value if math.isfinite(value) and value >= 0 else None
    except (TypeError, ValueError):
        return None


def api(service, action, version, payload, region, credentials):
    host = service + '.tencentcloudapi.com'
    stamp = int(time.time())
    date = dt.datetime.fromtimestamp(stamp, UTC).strftime('%Y-%m-%d')
    body = json.dumps(payload, ensure_ascii=False, separators=(',', ':')).encode('utf-8')
    sha = lambda value: hashlib.sha256(value).hexdigest()
    canonical = ('POST\n/\n\ncontent-type:application/json; charset=utf-8\nhost:' + host +
                 '\n\ncontent-type;host\n' + sha(body))
    scope = date + '/' + service + '/tc3_request'
    text = 'TC3-HMAC-SHA256\n' + str(stamp) + '\n' + scope + '\n' + sha(canonical.encode())
    def sign(key, value):
        return hmac.new(key, value.encode(), hashlib.sha256).digest()
    key = sign(sign(sign(('TC3' + credentials['secretkey']).encode(), date), service), 'tc3_request')
    signature = hmac.new(key, text.encode(), hashlib.sha256).hexdigest()
    headers = {
        'Content-Type': 'application/json; charset=utf-8', 'Host': host,
        'X-TC-Action': action, 'X-TC-Version': version, 'X-TC-Timestamp': str(stamp),
        'Authorization': 'TC3-HMAC-SHA256 Credential=' + credentials['secretid'] + '/' + scope +
                         ', SignedHeaders=content-type;host, Signature=' + signature,
    }
    if region:
        headers['X-TC-Region'] = region
    if credentials.get('token'):
        headers['X-TC-Token'] = credentials['token']
    request = urllib.request.Request('https://' + host, data=body, headers=headers)
    try:
        try:
            response = urllib.request.urlopen(request, timeout=10)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            data = json.loads(response.read(2 * 1024 * 1024))
        result = data['Response']
        if 'Error' in result:
            raise ProviderError(result['Error'].get('Code', 'ProviderError'))
        return result
    except ProviderError:
        raise
    except (OSError, ValueError, KeyError):
        raise ProviderError('QueryUnavailable')


def server_status(result, config):
    wanted_id, wanted_ip = config.get('instance_id'), config.get('public_ip')
    instances = result.get('InstanceSet')
    if not isinstance(instances, list):
        raise ProviderError('InvalidResponse')
    matches = []
    for item in instances:
        public_ips = item.get('PublicAddresses', item.get('PublicIpAddresses', []))
        if wanted_id and item.get('InstanceId') != wanted_id:
            continue
        if wanted_ip and wanted_ip not in public_ips:
            continue
        matches.append(item)
    if len(matches) != 1:
        raise ProviderError('InstanceNotMatched')
    item = matches[0]
    prepaid = item.get('InstanceChargeType') == 'PREPAID'
    expires = parse_time(item.get('ExpiredTime'))
    payg = str(item.get('InstanceChargeType', '')).startswith('POSTPAID')
    return {'id': 'server', 'name': '腾讯云服务器', 'source': 'tencent_api',
            'product': config.get('product'), 'billing_mode': 'prepaid' if prepaid else 'postpaid' if payg else 'unknown',
            'expires_at': iso(expires), 'instance_state': item.get('InstanceState'),
            'renewal': 'auto' if item.get('RenewFlag') == 'NOTIFY_AND_AUTO_RENEW' else 'manual' if item.get('RenewFlag') in ('NOTIFY_AND_MANUAL_RENEW', 'DISABLE_NOTIFY_AND_MANUAL_RENEW') else 'unknown',
            'detail': '自动续费' if item.get('RenewFlag') == 'NOTIFY_AND_AUTO_RENEW' else '未开启自动续费' if item.get('RenewFlag') in ('NOTIFY_AND_MANUAL_RENEW', 'DISABLE_NOTIFY_AND_MANUAL_RENEW') else ''}


def asr_status(orders, now):
    packages = []
    for item in orders:
        code, name = item.get('SubProductCode', ''), str(item.get('Name', ''))
        # Never use a recording-file, one-sentence, or translation pack for web realtime ASR.
        if code != 'sp_asr_realtime_prepay' and not (not code and '实时语音识别' in name and '翻译' not in name):
            continue
        expires = parse_time(item.get('ExpiryTime'))
        effective = parse_time(item.get('EffectiveTime'))
        remaining = finite(item.get('RestNumFloat', item.get('RestNum')))
        total = finite(item.get('TotalNumFloat', item.get('TotalNum')))
        if not expires or remaining is None or total is None:
            continue
        packages.append({'name': name[:120], 'expires_at': iso(expires), 'effective_at': iso(effective),
                         'remaining_seconds': remaining, 'total_seconds': total,
                         'active': (not effective or effective <= now) and expires > now,
                         'free': '免费' in name})
    packages.sort(key=lambda item: item['expires_at'])
    current = [p for p in packages if p['active'] and p['remaining_seconds'] > 0]
    selected = current[0] if current else next((p for p in reversed(packages) if not p['effective_at'] or parse_time(p['effective_at']) <= now), None)
    if selected is None:
        return {'id': 'tencent_asr', 'name': '腾讯云实时语音', 'source': 'tencent_api', 'billing_mode': 'unknown',
                'expires_at': None, 'packages': [], 'detail': '未查到实时识别资源包，按量计费状态未确认'}
    active = [p for p in packages if p['active']]
    return {'id': 'tencent_asr', 'name': '腾讯云实时语音', 'source': 'tencent_api', 'billing_mode': 'resource_pack',
            'expires_at': selected['expires_at'], 'package_name': selected['name'],
            'remaining_seconds': sum(p['remaining_seconds'] for p in active),
            'total_seconds': sum(p['total_seconds'] for p in active),
            'packages': packages, 'active_package_count': len(current),
            'detail': '当前免费资源包' if selected['free'] else '当前实时识别资源包'}


class ExpiryService:
    def __init__(self, base, clock=None, call=None):
        self.base = Path(base)
        self.clock = clock or (lambda: dt.datetime.now(UTC))
        self.call = call or api
        self.lock = threading.RLock()
        self.refreshing = False
        self.last_attempt = None
        self.snapshot = {'services': []}
        self.cache_file = self.base / 'service_expiry_cache.json'
        try:
            cached = json.loads(self.cache_file.read_text(encoding='utf-8-sig'))
            # Only documented public fields are ever returned from persisted state.
            if isinstance(cached.get('services'), list):
                self.snapshot = cached
        except (OSError, ValueError, AttributeError):
            pass

    def request_refresh(self):
        with self.lock:
            now = self.clock()
            if self.refreshing or self.last_attempt and (now - self.last_attempt).total_seconds() < 30:
                return False
            self.refreshing = True
            self.last_attempt = now
        threading.Thread(target=self._refresh_worker, name='cloud-expiry-query', daemon=True).start()
        return True

    def _load_credentials(self, config):
        path = config.get('credential_file') or 'asr_config.json'
        path = Path(path)
        if not path.is_absolute():
            path = self.base / path
        credentials = json.loads(path.read_text(encoding='utf-8-sig'))
        if not credentials.get('secretid') or not credentials.get('secretkey'):
            raise ProviderError('CredentialsMissing')
        return credentials

    def _query_server(self, config, credentials):
        cfg = config.get('server', {})
        product = cfg.get('product')
        if product not in ('cvm', 'lighthouse') or not cfg.get('instance_id') or not cfg.get('public_ip'):
            raise ProviderError('InstanceNotConfigured')
        result = self.call(product, 'DescribeInstances', '2020-03-24' if product == 'lighthouse' else '2017-03-12',
                           {'InstanceIds': [cfg['instance_id']]}, cfg.get('region', ''), credentials)
        return server_status(result, cfg)

    def _orders(self, available_type, config, credentials):
        collected = []
        for page in range(1, 31):
            result = self.call('asr', 'DescribePidOrders', '2019-06-14',
                               {'AvailableType': available_type, 'Page': page, 'PageSize': 100},
                               config.get('asr_region', 'ap-shanghai'), credentials)
            items = result.get('PidOrders')
            if not isinstance(items, list):
                raise ProviderError('InvalidResponse')
            collected.extend(items)
            if len(collected) >= int(result.get('TotalCount', len(collected))) or not items:
                return collected
        raise ProviderError('TooManyPackages')

    def _query_asr(self, config, credentials):
        orders = self._orders(1, config, credentials)
        status = asr_status(orders, self.clock())
        if not status.get('expires_at'):
            status = asr_status(self._orders(0, config, credentials), self.clock())
        return status

    def _refresh_worker(self):
        try:
            config = json.loads((self.base / 'service_expiry_config.json').read_text(encoding='utf-8-sig'))
            credentials = self._load_credentials(config)
            # Independent queries avoid making ASR display wait for a server API timeout.
            with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
                jobs = {key: pool.submit(fn, config, credentials) for key, fn in
                        [('server', self._query_server), ('tencent_asr', self._query_asr)]}
                updates = {}
                for key, future in jobs.items():
                    try:
                        updates[key] = (future.result(), None)
                    except Exception as error:
                        updates[key] = (None, error.code if isinstance(error, ProviderError) else 'QueryUnavailable')
            self._merge(updates)
        except Exception as error:
            code = error.code if isinstance(error, ProviderError) else 'ConfigurationUnavailable'
            self._merge({key: (None, code) for key in ('server', 'tencent_asr')})
        finally:
            with self.lock:
                self.refreshing = False

    def _merge(self, updates):
        now = iso(self.clock())
        with self.lock:
            prior = {item['id']: item for item in self.snapshot.get('services', []) if item.get('id') in ('server', 'tencent_asr')}
            rows = []
            for key in ('server', 'tencent_asr'):
                fresh, error = updates[key]
                row = copy.deepcopy(fresh or prior.get(key) or {'id': key, 'name': '腾讯云服务器' if key == 'server' else '腾讯云实时语音', 'expires_at': None, 'source': 'unknown'})
                row['query_at'] = now
                if fresh:
                    row['checked_at'] = now
                    row['query_error'] = None
                else:
                    row['query_error'] = error
                rows.append(row)
            self.snapshot = {'services': rows, 'updated_at': now}
            try:
                target = self.cache_file.with_suffix('.next.json')
                target.write_text(json.dumps(self.snapshot, ensure_ascii=False, indent=2), encoding='utf-8')
                os.replace(str(target), str(self.cache_file))
            except OSError:
                pass  # A cache write failure must not break the control website.

    def read(self, force=False):
        with self.lock:
            stale = not self.last_attempt or (self.clock() - self.last_attempt).total_seconds() >= REFRESH_SECONDS
        if force or stale:
            self.request_refresh()
        with self.lock:
            result = copy.deepcopy(self.snapshot)
            present = {item['id'] for item in result.get('services', [])}
            for key, name in [('server', '腾讯云服务器'), ('tencent_asr', '腾讯云实时语音')]:
                if key not in present:
                    result.setdefault('services', []).append({'id': key, 'name': name, 'expires_at': None, 'source': 'unknown'})
            now = self.clock()
            for item in result['services']:
                expires = parse_time(item.get('expires_at'))
                age = parse_time(item.get('checked_at'))
                item['stale'] = not age or (now - age).total_seconds() > REFRESH_SECONDS * 2 or bool(item.get('query_error'))
                seconds = (expires - now).total_seconds() if expires else None
                item['remaining_time_seconds'] = seconds
                item['status'] = ('expired' if seconds <= 0 else 'urgent' if seconds <= 7 * 86400 else 'warning' if seconds <= 30 * 86400 else 'ok') if seconds is not None else 'postpaid' if item.get('billing_mode') == 'postpaid' else 'unknown'
                if item['id'] == 'tencent_asr' and item.get('remaining_seconds') is not None:
                    item['quota_low'] = item['remaining_seconds'] <= 3600 or item.get('total_seconds', 0) > 0 and item['remaining_seconds'] / item['total_seconds'] <= .2
                    item['quota_exhausted'] = item['remaining_seconds'] <= 0
            result.update(server_time=iso(now), refreshing=self.refreshing, refresh_seconds=REFRESH_SECONDS)
            return result


if __name__ == '__main__':
    import argparse
    parser = argparse.ArgumentParser()
    parser.add_argument('--public-file', required=True)
    args = parser.parse_args()
    service = ExpiryService(Path(__file__).resolve().parent)
    service.last_attempt = service.clock()
    service.refreshing = True
    service._refresh_worker()
    payload = service.read()
    target = Path(args.public_file)
    staged = target.with_suffix('.next.json')
    staged.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding='utf-8')
    os.replace(str(staged), str(target))
    print('SERVICE_EXPIRY_UPDATED', payload['server_time'],
          ','.join(item['id'] + ':' + item['status'] for item in payload['services']))
