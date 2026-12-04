# Demo data

The `demo` profile loads a **synthetic** demonstration account so the app can be explored with realistic
Turkish content. Every person, project and event is fictional. Each team member's profile note reads
`[SENTETİK DEMO VERİSİ]`, which means "synthetic demo data".

## Loading it

```bash
scripts/load-demo.sh
```

The script:

1. creates `.env` if it is missing;
2. generates a random demo password if `MANAGEROS_DEMO_PASSWORD` is empty, and stores it in `.env`;
3. starts the stack with `MANAGEROS_CORE_PROFILES=demo`.

Sign in with:

- **Email:** `demo@manageros.local`
- **Password:** the value of `MANAGEROS_DEMO_PASSWORD` in `.env`

Safety rules in the seeder (`DemoDataSeeder`):

- It refuses to run together with the `prod` profile and stops startup with an error.
- It does nothing if the demo password is missing or shorter than 10 characters.
- It runs only once: if the demo account already exists, nothing is changed.
- It runs in a single transaction.

To reset the demo, remove the database volume and load again. This deletes **all** local data.

```bash
scripts/stop.sh --purge
```

```bash
scripts/load-demo.sh
```

## Contents

| Data | Details |
|---|---|
| Manager | "Demo Yönetici", Turkish UI, time zone Europe/Istanbul |
| Team | 16 members: 10 software developers and 6 business analysts, from junior to lead |
| Observations | Spread over about 10 months, with positive, neutral and developmental notes linked to role competencies and five fictional projects. Coverage is deliberately uneven, so some members trigger the limited-evidence warnings. |
| Follow-ups | Critical due today, overdue, waiting on others, upcoming and completed |
| Weekly agenda | Items for this week and last week, so carry-forward can be tried |
| Achievements | 2 |
| Strategic ideas | 2 |
| Meeting notes | 2 |
| Reports | 2 manually created examples |

The seeder uses a fixed random seed, so the content is the same on every load, while dates are relative to
the day of loading.

## Development profile

The `dev` profile (local `bootRun` without Docker) has development-only defaults, including the demo password
`Demo-Password-123`. Never use the `dev` profile on a shared machine or with real data.

It needs a running PostgreSQL and AI service. See [operations.md](operations.md#running-without-docker-for-the-services).
