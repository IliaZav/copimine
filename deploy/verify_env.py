"""Validate loaded release configuration without printing or using any secret."""
from argparse import ArgumentParser
from urllib.parse import urlsplit
from web.core import Config


def verify(cfg: Config, scope: str, require_links: bool) -> list[str]:
    errors: list[str] = []
    u = urlsplit(cfg.origin)
    if u.scheme != 'https' or cfg.insecure:
        errors.append('HTTPS and secure session cookies are mandatory.')
    if not cfg.smtp_host or not cfg.smtp_tls or not 1 <= cfg.smtp_port <= 65535:
        errors.append('Configure the actual TLS SMTP service.')
    if scope == 'mail':
        if bool(cfg.smtp_user) != bool(cfg.smtp_password):
            errors.append('Supply both SMTP username and password, or neither for an authorized local relay.')
        if cfg.bridge_token or cfg.economy_token:
            errors.append('Do not inject game tokens into the separate mail service.')
    else:
        if not cfg.bridge_token or not cfg.economy_token:
            errors.append('Provide both native loopback credentials.')
        if not all(1 <= p <= 65535 for p in (cfg.bridge_port, cfg.economy_port)):
            errors.append('Native loopback ports must be valid integers.')
        if len({cfg.bridge_port,cfg.economy_port,25847}) != 3:
            errors.append('Native endpoints and Uvicorn cannot share a port.')
        if cfg.smtp_password:
            errors.append('Put the SMTP password only in the separate mail service.')
        if require_links and not (cfg.client_url and cfg.client_sha256):
            errors.append('The verified Fabric download URL and SHA-256 are both required.')
        if require_links and not cfg.map_url:
            errors.append('Set the already verified live map route; do not link /map to itself.')
        if cfg.map_url and urlsplit(cfg.map_url).path.rstrip('/') == '/map':
            errors.append('The new /map landing and BlueMap must have separate routes.')
        if cfg.legacy_cm_url and urlsplit(cfg.legacy_cm_url).path.rstrip('/') == '/shop':
            errors.append('The new AR shop and separately retained paid-CM shop must not point to one another.')
    return errors


def main() -> None:
    parser = ArgumentParser(description=__doc__)
    parser.add_argument('scope', choices=['web','mail'])
    parser.add_argument('--require-links', action='store_true')
    args = parser.parse_args()
    try:
        cfg = Config.from_env()
    except (ValueError,TypeError):
        parser.exit(1, 'Invalid or missing environment configuration; no values logged.\n')
    problems = verify(cfg,args.scope,args.require_links)
    if problems:
        parser.exit(1, '\n'.join(problems)+'\n')
    print(f'COPIMINE_BLACK_CONFIG_OK scope={args.scope} network_calls=0')


if __name__ == '__main__':
    main()
