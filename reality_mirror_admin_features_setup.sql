-- Reality Mirror admin features migration.
-- Run once in Supabase Dashboard > SQL Editor after reviewing the project backup.
-- Does not delete or modify existing captions/categories.

-- Visitor tracking used by the admin dashboard.
create table if not exists public.app_analytics_sessions (
    session_id uuid primary key,
    device_id text not null,
    created_at timestamptz not null default now(),
    last_seen timestamptz not null default now()
);
create index if not exists app_analytics_sessions_last_seen_idx on public.app_analytics_sessions (last_seen);
create index if not exists app_analytics_sessions_created_at_idx on public.app_analytics_sessions (created_at);
alter table public.app_analytics_sessions enable row level security;
revoke all on public.app_analytics_sessions from anon, authenticated;

create or replace function public.record_app_analytics_session(p_session_id uuid, p_device_id text)
returns void language plpgsql security definer set search_path = public as $$
begin
    if p_session_id is null or p_device_id is null
       or length(trim(p_device_id)) < 8 or length(p_device_id) > 100 then
        raise exception 'Invalid analytics session';
    end if;
    insert into public.app_analytics_sessions(session_id, device_id, created_at, last_seen)
    values (p_session_id, p_device_id, now(), now())
    on conflict (session_id) do update set last_seen = now(), device_id = excluded.device_id;
end;
$$;
grant execute on function public.record_app_analytics_session(uuid, text) to anon, authenticated;

create table if not exists public.app_notices (
    id uuid primary key default gen_random_uuid(),
    title text not null check (length(trim(title)) between 1 and 140),
    message text not null check (length(trim(message)) between 1 and 4000),
    is_active boolean not null default true,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create index if not exists app_notices_active_created_idx
    on public.app_notices (is_active, created_at desc);

alter table public.app_notices enable row level security;
drop policy if exists "Public can read active Reality Mirror notices" on public.app_notices;
create policy "Public can read active Reality Mirror notices"
    on public.app_notices for select to anon, authenticated
    using (is_active = true or public.is_reality_mirror_admin());

drop policy if exists "Admins manage Reality Mirror notices" on public.app_notices;
create policy "Admins manage Reality Mirror notices"
    on public.app_notices for all to authenticated
    using (public.is_reality_mirror_admin())
    with check (public.is_reality_mirror_admin());
grant select on public.app_notices to anon, authenticated;
grant insert, update, delete on public.app_notices to authenticated;

create table if not exists public.app_ad_settings (
    id integer primary key check (id = 1),
    banner_enabled boolean not null default true,
    banner_unit_id text not null default 'ca-app-pub-3940256099942544/9214589741',
    updated_at timestamptz not null default now()
);

insert into public.app_ad_settings (id, banner_enabled, banner_unit_id)
values (1, true, 'ca-app-pub-3940256099942544/9214589741')
on conflict (id) do nothing;

alter table public.app_ad_settings enable row level security;
drop policy if exists "Public can read Reality Mirror ad settings" on public.app_ad_settings;
create policy "Public can read Reality Mirror ad settings"
    on public.app_ad_settings for select to anon, authenticated
    using (true);

drop policy if exists "Admins manage Reality Mirror ad settings" on public.app_ad_settings;
create policy "Admins manage Reality Mirror ad settings"
    on public.app_ad_settings for all to authenticated
    using (public.is_reality_mirror_admin())
    with check (public.is_reality_mirror_admin());
grant select on public.app_ad_settings to anon, authenticated;
grant update on public.app_ad_settings to authenticated;

create table if not exists public.admin_device_sessions (
    session_id uuid primary key,
    user_id uuid not null references auth.users(id) on delete cascade,
    device_id text not null,
    device_name text not null default 'Android device',
    created_at timestamptz not null default now(),
    last_seen timestamptz not null default now(),
    revoked_at timestamptz,
    is_active boolean not null default true
);

create index if not exists admin_device_sessions_user_active_idx
    on public.admin_device_sessions (user_id, is_active, last_seen desc);

alter table public.admin_device_sessions enable row level security;
revoke all on public.admin_device_sessions from anon, authenticated;

-- Server-side request gate: authenticated admin requests must carry the active device-session ID.
-- The Android app sends this header on protected PostgREST and Storage requests.
create or replace function public.is_reality_mirror_admin_device_request_valid()
returns boolean
language plpgsql
security definer
set search_path = public
as $$
declare
    request_session_id text;
begin
    if not public.is_reality_mirror_admin() then
        return true;
    end if;
    request_session_id := nullif(
        coalesce(current_setting('request.headers', true), '{}')::jsonb ->> 'x-admin-device-session-id',
        ''
    );
    if request_session_id is null then
        return false;
    end if;
    return exists (
        select 1 from public.admin_device_sessions s
        where s.session_id::text = request_session_id
          and s.user_id = auth.uid()
          and s.is_active = true
          and s.revoked_at is null
    );
exception when others then
    return false;
end;
$$;
grant execute on function public.is_reality_mirror_admin_device_request_valid() to authenticated;

-- Restrictive policies make device-session revocation enforceable at the database layer.
-- Non-admin authenticated users are unaffected; Reality Mirror admins need an active session header.
drop policy if exists "Require active Reality Mirror admin device session" on public.captions;
create policy "Require active Reality Mirror admin device session"
    on public.captions as restrictive for all to authenticated
    using (public.is_reality_mirror_admin_device_request_valid())
    with check (public.is_reality_mirror_admin_device_request_valid());

drop policy if exists "Require active Reality Mirror admin device session" on public.categories;
create policy "Require active Reality Mirror admin device session"
    on public.categories as restrictive for all to authenticated
    using (public.is_reality_mirror_admin_device_request_valid())
    with check (public.is_reality_mirror_admin_device_request_valid());

drop policy if exists "Require active Reality Mirror admin device session" on public.app_notices;
create policy "Require active Reality Mirror admin device session"
    on public.app_notices as restrictive for all to authenticated
    using (public.is_reality_mirror_admin_device_request_valid())
    with check (public.is_reality_mirror_admin_device_request_valid());

drop policy if exists "Require active Reality Mirror admin device session" on public.app_ad_settings;
create policy "Require active Reality Mirror admin device session"
    on public.app_ad_settings as restrictive for all to authenticated
    using (public.is_reality_mirror_admin_device_request_valid())
    with check (public.is_reality_mirror_admin_device_request_valid());

drop policy if exists "Require active Reality Mirror admin device session for image bucket" on storage.objects;
create policy "Require active Reality Mirror admin device session for image bucket"
    on storage.objects as restrictive for all to authenticated
    using (bucket_id <> 'reality-mirror-images' or public.is_reality_mirror_admin_device_request_valid())
    with check (bucket_id <> 'reality-mirror-images' or public.is_reality_mirror_admin_device_request_valid());


create or replace function public.register_admin_device_session(
    p_session_id uuid,
    p_device_id text,
    p_device_name text
)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
    if auth.uid() is null or not public.is_reality_mirror_admin() then
        raise exception 'Admin access required';
    end if;
    if p_session_id is null or p_device_id is null
       or length(trim(p_device_id)) < 8 or length(p_device_id) > 100 then
        raise exception 'Invalid device session';
    end if;

    -- A revoked session ID can never be reactivated. A fresh password login creates a new UUID.
    if exists (
        select 1 from public.admin_device_sessions s
        where s.session_id = p_session_id
          and (s.user_id <> auth.uid() or s.is_active = false or s.revoked_at is not null)
    ) then
        raise exception 'This device session has already been revoked. Sign in again to create a new session.';
    end if;

    update public.admin_device_sessions
       set is_active = false, revoked_at = now()
     where user_id = auth.uid()
       and session_id <> p_session_id
       and is_active = true;

    insert into public.admin_device_sessions
        (session_id, user_id, device_id, device_name, created_at, last_seen, revoked_at, is_active)
    values
        (p_session_id, auth.uid(), p_device_id,
         coalesce(nullif(trim(p_device_name), ''), 'Android device'),
         now(), now(), null, true)
    on conflict (session_id) do update
       set user_id = excluded.user_id,
           device_id = excluded.device_id,
           device_name = excluded.device_name,
           last_seen = now(),
           revoked_at = null,
           is_active = true;
end;
$$;

create or replace function public.is_admin_device_session_active(p_session_id uuid)
returns boolean
language sql
security definer
set search_path = public
as $$
    select exists (
        select 1 from public.admin_device_sessions s
        where s.session_id = p_session_id
          and s.user_id = auth.uid()
          and s.is_active = true
          and s.revoked_at is null
    );
$$;

create or replace function public.record_admin_device_heartbeat(p_session_id uuid)
returns boolean
language plpgsql
security definer
set search_path = public
as $$
begin
    update public.admin_device_sessions
       set last_seen = now()
     where session_id = p_session_id
       and user_id = auth.uid()
       and is_active = true
       and revoked_at is null;
    return found;
end;
$$;

grant execute on function public.register_admin_device_session(uuid, text, text) to authenticated;
grant execute on function public.is_admin_device_session_active(uuid) to authenticated;
grant execute on function public.record_admin_device_heartbeat(uuid) to authenticated;

create or replace function public.revoke_admin_device_session(p_session_id uuid)
returns boolean
language plpgsql
security definer
set search_path = public
as $$
begin
    update public.admin_device_sessions
       set is_active = false, revoked_at = now()
     where session_id = p_session_id
       and user_id = auth.uid()
       and is_active = true;
    return found;
end;
$$;
grant execute on function public.revoke_admin_device_session(uuid) to authenticated;

-- Update timestamps consistently.
create or replace function public.set_reality_mirror_updated_at()
returns trigger
language plpgsql
as $$
begin
    new.updated_at = now();
    return new;
end;
$$;

drop trigger if exists app_notices_updated_at on public.app_notices;
create trigger app_notices_updated_at before update on public.app_notices
for each row execute function public.set_reality_mirror_updated_at();

drop trigger if exists app_ad_settings_updated_at on public.app_ad_settings;
create trigger app_ad_settings_updated_at before update on public.app_ad_settings
for each row execute function public.set_reality_mirror_updated_at();

-- Correct the visitor metric to count unique devices for today's visitors.
create or replace function public.get_app_analytics()
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    dhaka_midnight timestamptz;
    result jsonb;
begin
    if not public.is_reality_mirror_admin()
       or not public.is_reality_mirror_admin_device_request_valid() then
        raise exception 'Admin access required or device session revoked';
    end if;

    dhaka_midnight :=
        (date_trunc('day', now() at time zone 'Asia/Dhaka')
         at time zone 'Asia/Dhaka');

    select jsonb_build_object(
        'active_users',
        (
            select count(distinct device_id)
            from public.app_analytics_sessions
            where last_seen >= now() - interval '5 minutes'
        ),
        'today_visits',
        (
            select count(distinct device_id)
            from public.app_analytics_sessions
            where created_at >= dhaka_midnight
              and created_at < dhaka_midnight + interval '1 day'
        )
    ) into result;

    return result;
end;
$$;

grant execute on function public.get_app_analytics() to authenticated;
