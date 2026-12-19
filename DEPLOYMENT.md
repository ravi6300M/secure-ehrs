# Shareable demo deployment

This repository can deploy the complete Spring Boot site and API to Render from its Render Blueprint. The Blueprint includes a web service and a PostgreSQL database in Singapore.

## Publish the site

1. Push this repository to GitHub.
2. Open [Deploy this repository to Render](https://render.com/deploy?repo=https://github.com/ravi6300M/secure-ehrs) and connect the GitHub account that can access the repository.
3. Review the Blueprint resources and enter a unique admin password of at least 16 characters when Render prompts for `EHR_BOOTSTRAP_ADMIN_PASSWORD`. The initial administrator email is `admin@secureehrs.com`.
4. Deploy the Blueprint. Render builds the Docker image, creates the database and service, and assigns a public `onrender.com` URL. The service name in `render.yaml` is `secure-ehrs-demo`, so the expected URL is `https://secure-ehrs-demo.onrender.com` if that name is available.

The application uses the Render PostgreSQL database for accounts and records. Render generates the JWT and AES storage keys. Keep those environment values stable after deployment; changing them can invalidate sessions or make encrypted files unreadable.

## Free-tier limits

This is an academic demo and must use synthetic data only. Render's free web service sleeps after 15 minutes without traffic and can take about a minute to wake. The free PostgreSQL database expires 30 days after creation. The free web service also has an ephemeral file system, so uploaded encrypted attachments can disappear on a restart or redeploy. See [Render free-plan limits](https://render.com/docs/free).

For a continuously available site with durable attachments and database backups, upgrade the web service and database and move encrypted attachments to durable object storage before sharing it for ongoing use.
