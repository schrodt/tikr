**English** · [Deutsch](../de/getting-started.md)

# Getting started

## Install the app

tikr is not available in the Play Store. The app is distributed as an APK file through the repository's releases.

1. On your phone, open the repository's **Releases** page and download the file `tikr-<version>.apk` from the
   latest release.
2. Open the file. The first time, Android asks whether your browser or file manager may install apps
   (“Install unknown apps”). Allow this for that app.
3. Tap **Install**.

You need **Android 8.0** or newer. Next to the APK there is a file `SHA256SUMS.txt` with the checksum, in case you
want to verify the download.

> On Android 13 and later, tikr asks on first start whether it may show notifications. Without this permission, the
> notification with the running time is missing; everything else works.

## Updates

When there is a new version, tikr shows a hint on **Today**. Download the new APK and install it over the existing app. Your data is kept.

- **Versions with a hyphen** such as `0.6.0-rc1` are pre-releases for testing.
- **Upgrading from 0.4.1 or older:** These versions had a different package ID. That is why tikr 0.4.2 and newer
  is installed next to the old app. Transfer your data with the [Nextcloud backup](nextcloud.md#backup-and-sync)
  and then uninstall the old app.

## Setup

At the start, it is worth taking a look at these sections under **Options** (bottom right):

| Section | What you set |
|---|---|
| **Working time** | Target hours per week, workdays, statutory breaks, minimum duration for timer entries, reminders, days without target |
| **Connections** | Link Nextcloud, TMetric and other services (optional) |
| **Appearance** | Theme (System, Light, Dark), system colors, language, notification |
| **Data & export** | Name on reports (shown on the PDF timesheet) |

The target hours are spread evenly across your workdays. From this, tikr calculates the daily target and the
balance.

## Create projects (optional)

You only need projects if you want to assign or bill your time.

1. Tap **Projects** at the bottom.
2. If needed, first create a client under **Clients**.
3. Under **Projects**, tap **+** to create a project: name, color, client, hourly rate and whether it is billable.

With the **Private** switch, a project's time does not count as work time. Once connections are set up, you choose
under [Send to](app.md#send-to) where its times go.

If you work with TMetric, you can also [import the projects from TMetric](tmetric.md#import-projects).

## Track time

1. On **Today**, tap **Clock in**. The timer runs, and the ring at the top shows the day's working time.
2. Choose a project under **Quick start** or **Switch project**. Switching ends the current segment and starts a
   new entry from now.
3. **Break** pauses the time, **Resume** continues it.
4. **Clock out** ends the working day. If “Add statutory breaks” is turned on, tikr tops up the break to the
   legal minimum (30 minutes after 6 hours, 45 minutes after 9 hours).

You can add forgotten times under **Entries** with **+**.

What comes next is described in [Using the app](app.md). To connect other services, see
[Nextcloud](nextcloud.md), [TMetric](tmetric.md), [Project overview](overview.md), [Integrations](interfaces.md) and [Server](server.md).
