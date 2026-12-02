-- Install gate for kid kiosks (order wo-20261202-83b7d906). Applied to Supabase zdmxqzkqutizehynqojk as migration
-- greg_install_gate on 2026-12-02.
-- David: "i want him to be able to browse, but the download approval needs me".
-- The kiosk app (InstallGate.java) files a request when a new app lands; David answers it on Greg's asks screen
-- (portfolio.greg_asks, once/no only, never "Always allow"); the app resumes the package only after it reads
-- "approved" back from greg_install_request_status itself.
-- The table has RLS on and no policies: anon reaches it only through these three functions.

create table if not exists public.greg_install_requests (
  id           text primary key default ('ir-' || substr(md5(gen_random_uuid()::text), 1, 12)),
  person       text not null check (person ~ '^[a-z]{2,20}$'),
  package      text not null check (length(package) <= 200 and package ~ '^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$'),
  app_name     text check (app_name is null or length(app_name) <= 80),
  ask_id       text references portfolio.greg_asks(id),
  created_at   timestamptz not null default now(),
  installed_at timestamptz
);
create index if not exists greg_install_requests_person_idx on public.greg_install_requests (person, created_at desc);
alter table public.greg_install_requests enable row level security;

-- Which kiosks may file requests. Adding a child is a one-line change here.
create or replace function public.greg_install_gate_people() returns text[]
language sql immutable as $$ select array['dwight'] $$;

create or replace function public.greg_install_request_status(p_id text)
returns jsonb
language sql stable security definer set search_path = '' as $$
  select jsonb_build_object(
    'id', r.id, 'person', r.person, 'package', r.package, 'app_name', r.app_name,
    'requested_at', r.created_at, 'answered_at', a.answered_at,
    'status', case
      when r.installed_at is not null then 'installed'
      when a.status = 'allowed' and a.answered_at > now() - interval '24 hours' then 'approved'
      when a.status = 'allowed' then 'expired'
      when a.status = 'denied' then 'denied'
      when a.status = 'withdrawn' then 'withdrawn'
      else 'waiting' end)
  from public.greg_install_requests r
  left join portfolio.greg_asks a on a.id = r.ask_id
  where r.id = p_id
$$;

create or replace function public.greg_request_install(p_person text, p_package text, p_app_name text default null)
returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
declare
  v_person text := lower(trim(coalesce(p_person, '')));
  v_pkg    text := trim(coalesce(p_package, ''));
  v_name   text := nullif(left(regexp_replace(coalesce(p_app_name, ''), '[[:cntrl:]<>]', '', 'g'), 80), '');
  v_label  text;
  v_id     text;
  v_ask    text;
  v_open   int;
begin
  if not v_person = any (public.greg_install_gate_people()) then
    return jsonb_build_object('ok', false, 'error', 'unknown_person');
  end if;
  if length(v_pkg) > 200 or v_pkg !~ '^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$' then
    return jsonb_build_object('ok', false, 'error', 'bad_package');
  end if;

  -- One open request per app: asking twice returns the first one.
  select r.id into v_id
  from public.greg_install_requests r
  left join portfolio.greg_asks a on a.id = r.ask_id
  where r.person = v_person and r.package = v_pkg and r.installed_at is null
    and (a.status = 'waiting' or (a.status = 'allowed' and a.answered_at > now() - interval '24 hours'))
  order by r.created_at desc limit 1;
  if v_id is not null then
    return jsonb_build_object('ok', true, 'repeat', true) || public.greg_install_request_status(v_id);
  end if;

  -- Cap what can pile up on David's asks screen (the anon key is public).
  select count(*) into v_open
  from public.greg_install_requests r join portfolio.greg_asks a on a.id = r.ask_id
  where r.person = v_person and a.status = 'waiting';
  if v_open >= 5 then
    return jsonb_build_object('ok', false, 'error', 'too_many_waiting');
  end if;

  v_label := coalesce(v_name, v_pkg);
  v_id := 'ir-' || substr(md5(gen_random_uuid()::text), 1, 12);
  insert into portfolio.greg_asks (kind, scope_key, scope_label, title, ask, preview, why, project, filed_by, options, dedupe_key)
  values (
    'config',
    'config:install-app:' || v_person,
    'app installs on ' || initcap(v_person) || '''s phone',
    initcap(v_person) || ' wants to install ' || v_label,
    'Let ' || initcap(v_person) || ' install ' || v_label || ' (' || v_pkg || ') on his phone?',
    'Approving opens a 10-minute window on his phone for this one app only, then installs lock again. '
      || 'Play Store page: https://play.google.com/store/apps/details?id=' || v_pkg,
    'He asked from his phone.',
    'gregore',
    'kiosk:' || v_person || '-phone',
    array['once', 'no'],
    'install:' || v_id)
  returning id into v_ask;

  insert into public.greg_install_requests (id, person, package, app_name, ask_id)
  values (v_id, v_person, v_pkg, v_name, v_ask);

  return jsonb_build_object('ok', true, 'repeat', false) || public.greg_install_request_status(v_id);
end $$;

-- Called by the kiosk app once it has resumed the approved package, so one yes covers one app.
create or replace function public.greg_install_request_done(p_id text)
returns jsonb
language plpgsql volatile security definer set search_path = '' as $$
begin
  update public.greg_install_requests r set installed_at = now()
  from portfolio.greg_asks a
  where r.id = p_id and a.id = r.ask_id and a.status = 'allowed' and r.installed_at is null;
  return public.greg_install_request_status(p_id);
end $$;

revoke all on function public.greg_request_install(text, text, text) from public;
revoke all on function public.greg_install_request_status(text) from public;
revoke all on function public.greg_install_request_done(text) from public;
grant execute on function public.greg_request_install(text, text, text) to anon, authenticated, service_role;
grant execute on function public.greg_install_request_status(text) to anon, authenticated, service_role;
grant execute on function public.greg_install_request_done(text) to anon, authenticated, service_role;
