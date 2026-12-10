# Privacy policy — Family planner

*Last updated: December 9, 2026*

Family planner is a free, open-source app. It has **no server**: the developer does not receive, store or see any of your data. The app talks directly from your phone to Google's APIs.

## Google user data accessed

When you sign in, the app accesses the following data from your Google account:

- **Identity**: your email address, name and profile picture, to identify you in the app.
- **Google Calendar** (scope `https://www.googleapis.com/auth/calendar`), only after you grant it on Google's consent screen:
  - the list of your calendars, to find the family planning calendars;
  - the events of those calendars (day types, notes, family configuration), which the app reads, creates, edits and deletes;
  - the calendars themselves, which the app creates, renames and deletes (the "FamilyPlanner" calendars);
  - the sharing settings of those calendars, which an administrator reads and changes to give or remove access to a family member;
  - the events of the Google public-holidays calendar (read only).

The app does not read your other calendars' events beyond what its features require, and it never accesses Gmail, Drive, Contacts or any other Google service. It receives no aggregated or anonymized Google data: only your own raw data.

## How the data is used

Google user data is used only to provide the app's user-facing features: showing and editing the family schedule, importing public and school holidays, sharing the schedule with family members, and displaying it offline. It is not used for advertising, profiling, lending, or any other purpose, and it is not used to develop, improve or train AI/ML models. The app uses no AI/ML model.

## Sharing and transfer

- **Nobody receives your Google data from us.** There is no developer server, no advertising network, no data broker and no analytics or crash-reporting service.
- Calendars you share with other family members are visible to them, according to the Google Calendar permissions you grant. Sharing is an explicit action by an administrator.
- To import school holidays, an administrator's app queries the French Ministry of Education open-data service (`data.education.gouv.fr`) with a school zone (A, B or C) and a date. **No Google data is sent** in this request.

## Protection

- All exchanges with Google use HTTPS.
- The app has no server and keeps no Google data outside your Google account and your phone.
- The Google access token is obtained on demand from Google Play services and is not copied, logged or sent anywhere else.
- The local cache sits in the app's private storage on your device (not readable by other apps), and Android backup is disabled for the app.
- Access is limited to the permissions you grant, and you can revoke it at any time.

## Retention and deletion

- **Google Calendar data** stays in your Google account for as long as you keep it. The developer holds no copy.
- **Local cache**: a copy of the recently viewed months is kept on your device for offline display. It is deleted when you sign out or uninstall the app.
- **To delete your schedule data**: delete the "FamilyPlanner" calendars in Google Calendar.
- **To stop all access**: revoke the app at <https://myaccount.google.com/permissions>. The app can then no longer read or write anything in your account.
- Because the developer stores nothing, there is nothing to delete on our side. You can also write to us (see Contact) with any request.

## Limited Use

The use and transfer to any other app of information received from Google APIs adheres to the [Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy), including the Limited Use requirements. In particular:

- Google user data is used only to provide or improve the app's user-facing features.
- It is not transferred or sold to third parties, except as needed to provide those features, to comply with the law, or as part of a merger or acquisition with prior notice.
- It is not used for targeted advertising or lending purposes.
- No human reads it, since the developer has no access to it.

## What we do not do

- No ads and no advertising ID.
- No third-party analytics or crash reporting.
- No sale or sharing of data with third parties.

## Audience

The app is intended for adults (18 and over).

## Language

The app is currently available in French only. An English version is coming soon.

## Contact

Questions: **2ee3m3x0v@mozmail.com**.
