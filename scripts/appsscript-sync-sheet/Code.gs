/**
 * FamilyPlanner → Google Sheets : synchronisation en sens unique (agenda → feuille).
 *
 * Source de vérité : les agendas Google Calendar de l'application Android, exactement
 * comme app/src/main/java/com/familyplanner/data/google/EventMapper.kt les lit :
 *
 *  - Agenda « config » : événements all-day du 2000-01-01 avec extendedProperties.private
 *    { app: "familyplanner", entry: "META" | "USER_DEF" | "CALENDAR_DEF" | "EVENT_TYPE_DEF", ... }.
 *  - Agendas des membres : une saisie par jour, all-day, avec
 *    { app: "familyplanner", entry: "DAY", typeId, updatedBy } ; la note est la description.
 *  - Agenda « Congés collectifs » : entrées ENTRY_HOLIDAY (kind=SCHOOL pour le scolaire).
 *  - Jour fériés : agenda public Google (les « observances » sont écartées).
 *
 * La feuille est toujours écrasée par les agendas : aucun changement saisi dans la feuille
 * n'est renvoyé vers Google Calendar. Chaque synchronisation reconstruit la plage.
 *
 * Installation : voir scripts/appsscript-sync-sheet/README.md.
 */

var APP = 'familyplanner';
var K_APP = 'app';
var K_ENTRY = 'entry';
var ENTRY_META = 'META';
var ENTRY_USER = 'USER_DEF';
var ENTRY_CALENDAR = 'CALENDAR_DEF';
var ENTRY_TYPE = 'EVENT_TYPE_DEF';
var ENTRY_DAY = 'DAY';
var ENTRY_HOLIDAY = 'HOLIDAY';
var KIND_SCHOOL = 'SCHOOL';
var CONFIG_CALENDAR_NAME = 'config';
var DEFAULT_COLOR = '#9E9E9E';

var SETTINGS_SHEET = 'Paramètres';
var SYNC_HEADER = {
  family: 'Famille',
  month: 'Mois (AAAA-MM)',
  configCalendarId: 'Id agenda config',
  publicHolidaysCalId: 'Id agenda jours fériés (facultatif)',
  showNotes: 'Afficher les notes (oui/non)',
  showCodes: 'Afficher les codes de type (oui/non)',
  lastSync: 'Dernière synchro'
};

function onOpen() {
  SpreadsheetApp.getUi()
    .createMenu('FamilyPlanner')
    .addItem('Synchroniser le mois', 'syncMonth')
    .addItem('Vérifier les accès', 'checkAccess')
    .addItem('Réinitialiser les paramètres', 'resetSettings')
    .addToUi();
}

/**
 * Diagnostic : pour chaque agenda de la config, ce que le compte du script voit
 * réellement (liste, lecture directe), plus l'e-mail du compte et le partage Acl.
 */
function checkAccess() {
  var settings = readSettings();
  var config;
  try {
    config = resolveConfig(settings);
  } catch (e) {
    SpreadsheetApp.getUi().alert(e.message + '\n\nTests de lecture de l\'agenda de config :\n' +
      probeCalendar(settings.configCalendarId).join('\n'));
    return;
  }
  var email = Session.getEffectiveUser().getEmail();
  var lines = [
    'Compte du script : ' + (email || 'inconnu (exécution anonyme)'),
    'Membres déclarés : ' + (config.users.map(function (u) { return u.displayName + ' <' + u.email + '>'; }).join(', ') || '(aucun)'),
    '',
    'Agendas de la famille :'
  ];
  var ids = [settings.configCalendarId, config.meta.holidaysCalId]
    .concat(config.calendars.map(function (c) { return c.googleCalendarId; }))
    .filter(function (id, i, arr) { return id && arr.indexOf(id) === i; });
  var listed = {};
  (Calendar.CalendarList.list({ showHidden: true, maxResults: 250 }).items || []).forEach(function (item) {
    listed[item.id] = item;
  });
  ids.forEach(function (id) {
    var name = (config.calendars.filter(function (c) { return c.googleCalendarId === id; })[0] || {}).name ||
      (id === config.meta.holidaysCalId ? 'Congés collectifs' : 'config');
    var inList = listed[id] ? (listed[id].hidden ? 'dans la liste (masqué)' : 'dans la liste (affiché)') : 'PAS dans la liste du compte';
    var readable;
    try {
      Calendar.Events.list(id, { maxResults: 1, timeMin: new Date().toISOString() });
      readable = 'lisible';
    } catch (e) {
      readable = 'ERREUR : ' + e.message.split('\n')[0];
    }
    var acl = '';
    try {
      var rules = Calendar.Acl.list(id).items || [];
      var mine = rules.filter(function (r) {
        return r.scope && r.scope.value && String(r.scope.value).toLowerCase() === String(email).toLowerCase();
      });
      acl = mine.length ? 'partage trouvé : ' + mine[0].role : 'aucun partage pour ce compte';
    } catch (e) {
      acl = 'Acl illisible : ' + e.message.split('\n')[0];
    }
    lines.push('• ' + name + ' — ' + id + '\n    ' + inList + ' · ' + readable + ' · ' + acl);
  });
  if (config.users.length && email && !config.users.some(function (u) { return u.email === email.toLowerCase(); })) {
    lines.push('', "Attention : le compte du script n'est pas dans les membres déclarés de la famille.");
  }
  SpreadsheetApp.getUi().alert(lines.join('\n'));
}

/** Menue → synchro complète : paramètres, config, saisies, congés, fériés, légende. */
function syncMonth() {
  var settings = readSettings();
  var config = resolveConfig(settings);
  var range = monthRange(settings.month);
  var warnings = [];
  var events = loadDayEvents(config, range, warnings);
  var holidays = loadHolidays(settings, config, range, warnings);
  writeSheet(settings, config, range, events, holidays);
  stampSync();
  var message = 'Synchronisation terminée : ' + settings.month;
  if (warnings.length) {
    message += '\n\nAgendas ignorés (supprimés ou non partagés avec ce compte) :\n' +
      warnings.join('\n') + '\n\nMenu FamilyPlanner → « Vérifier les accès » pour le détail.';
  }
  SpreadsheetApp.getUi().alert(message);
}

// ---------------------------------------------------------------------------------------
// Paramètres
// ---------------------------------------------------------------------------------------

function readSettings() {
  var ss = SpreadsheetApp.getActive();
  var sheet = ss.getSheetByName(SETTINGS_SHEET) || ss.insertSheet(SETTINGS_SHEET);
  if (sheet.getLastRow() === 0) {
    sheet.getRange(1, 1, 7, 2).setValues([
      [SYNC_HEADER.configCalendarId, detectConfigCalendarId() || ''],
      [SYNC_HEADER.month, Utilities.formatDate(new Date(), Session.getScriptTimeZone(), 'yyyy-MM')],
      [SYNC_HEADER.publicHolidaysCalId, ''],
      [SYNC_HEADER.showNotes, 'oui'],
      [SYNC_HEADER.showCodes, 'non'],
      [SYNC_HEADER.family, ''],
      [SYNC_HEADER.lastSync, '']
    ]);
    sheet.setColumnWidth(1, 260);
  }
  var values = sheet.getRange(1, 1, Math.max(sheet.getLastRow(), 1), 2).getValues();
  var map = {};
  values.forEach(function (row) { map[String(row[0])] = String(row[1]); });
  var settings = {
    configCalendarId: map[SYNC_HEADER.configCalendarId].trim(),
    month: map[SYNC_HEADER.month].trim(),
    publicHolidaysCalId: map[SYNC_HEADER.publicHolidaysCalId].trim(),
    showNotes: map[SYNC_HEADER.showNotes].toLowerCase() !== 'non',
    showCodes: map[SYNC_HEADER.showCodes].toLowerCase() === 'oui',
    familyName: map[SYNC_HEADER.family] || ''
  };
  if (!settings.configCalendarId) {
    throw new Error(
      "Impossible de trouver l'agenda de config automatiquement. " +
      "Ouvrez Google Agenda → Paramètres de l'agenda « FamilyPlanner – <famille> – config » " +
      "→ « Intégrer l'agenda » et copiez l'ID (il finit par @group.calendar.google.com) " +
      "dans la cellule « Id agenda config ». Attention : cet agenda est masqué " +
      "(il apparaît décoché dans la liste des agendas) et le compte Google du script " +
      "doit y avoir accès.");
  }
  if (!/^\d{4}-\d{2}$/.test(settings.month)) {
    throw new Error('Le mois doit être au format AAAA-MM, par exemple 2025-08.');
  }
  return settings;
}

/**
 * Devine l'agenda de config. C'est un agenda séparé, masqué pour les membres
 * (ConfigRepositoryImpl.subscribe(hidden = true)) et portant le marqueur
 * « familyplanner:config:v1 » dans sa description : on liste donc aussi les agendas masqués.
 */
function detectConfigCalendarId() {
  var items = Calendar.CalendarList.list({ showHidden: true, maxResults: 250 }).items || [];
  for (var i = 0; i < items.length; i++) {
    var description = String(items[i].description || '');
    if (description.indexOf('familyplanner:config:v1') >= 0) {
      return items[i].id;
    }
  }
  // Repli sur le nom, au cas où la description aurait été perdue.
  for (var i = 0; i < items.length; i++) {
    var summary = items[i].summaryOverride || items[i].summary || '';
    if (summary.indexOf('FamilyPlanner') === 0 && summary.indexOf(CONFIG_CALENDAR_NAME) >= 0) {
      return items[i].id;
    }
  }
  return '';
}

/**
 * Config de la famille. L'Id enregistré dans « Paramètres » peut être périmé (famille
 * changée, agenda supprimé ou plus partagé) : on se rabat alors sur les agendas de config
 * visibles par le compte, comme ConfigRepositoryImpl.discoverFamilies, et on corrige la cellule.
 */
function resolveConfig(settings) {
  var failure = '';
  try {
    var config = loadConfig(settings.configCalendarId);
    if (config.meta) { return config; }
    failure = "l'agenda ne contient pas de configuration FamilyPlanner";
  } catch (e) {
    failure = e.message;
  }
  var found = configCandidates()
    .filter(function (c) { return c.id !== settings.configCalendarId; })
    .map(function (c) {
      try { return { id: c.id, config: loadConfig(c.id) }; } catch (e) { return null; }
    })
    .filter(function (c) { return c && c.config.meta; });
  if (settings.familyName) {
    var sameFamily = found.filter(function (c) { return c.config.meta.familyName === settings.familyName; });
    if (sameFamily.length) { found = sameFamily; }
  }
  if (found.length === 1) {
    setSetting(SYNC_HEADER.configCalendarId, found[0].id);
    settings.configCalendarId = found[0].id;
    return found[0].config;
  }
  if (found.length > 1) {
    throw new Error(
      "L'agenda de config « " + settings.configCalendarId + " » est illisible et plusieurs familles " +
      'sont accessibles : ' + found.map(function (c) { return c.config.meta.familyName + ' → ' + c.id; }).join(' ; ') +
      ". Recopiez l'Id voulu dans « Id agenda config » (onglet Paramètres).");
  }
  throw new Error(
    "Agenda de configuration introuvable ou illisible : « " + settings.configCalendarId + ' ». ' +
    accountDiagnosis(settings.configCalendarId) + ' Détail : ' + failure);
}

/** Teste plusieurs formes de lecture d'un agenda, pour isoler celle que Google refuse. */
function probeCalendar(id) {
  var probes = [
    ['calendars.get', function () { Calendar.Calendars.get(id); }],
    ['events.list minimal', function () { Calendar.Events.list(id, { maxResults: 1 }); }],
    ['events.list filtre appli', function () {
      Calendar.Events.list(id, { maxResults: 1, privateExtendedProperty: K_APP + '=' + APP });
    }],
    ['events.list plage de dates', function () {
      Calendar.Events.list(id, { maxResults: 1, timeMin: new Date(2000, 0, 1).toISOString(), timeMax: new Date().toISOString() });
    }],
    ['CalendarApp', function () {
      var cal = CalendarApp.getCalendarById(id);
      if (!cal) { throw new Error('null'); }
      cal.getEvents(new Date(1999, 11, 31), new Date(2000, 0, 3));
    }]
  ];
  return probes.map(function (p) {
    try { p[1](); return '• ' + p[0] + ' : OK'; } catch (e) { return '• ' + p[0] + ' : ' + String(e.message).split('\n')[0]; }
  });
}

/**
 * Ce que voit réellement le compte qui exécute le script. Piège fréquent : avec plusieurs
 * comptes Google connectés dans le navigateur, Apps Script s'exécute sous le compte par
 * défaut (le premier connecté), pas forcément celui qui a ouvert le Sheet.
 */
function accountDiagnosis(calendarId) {
  var effective = '';
  var active = '';
  try { effective = Session.getEffectiveUser().getEmail(); } catch (e) { /* scope absent */ }
  try { active = Session.getActiveUser().getEmail(); } catch (e) { /* scope absent */ }
  var parts = ['Le script s\'exécute sous le compte « ' + (effective || 'inconnu') + ' »' +
    (active && active !== effective ? ' (Sheet ouvert par « ' + active + ' »)' : '') + '.'];
  var items = [];
  try {
    items = Calendar.CalendarList.list({ showHidden: true, maxResults: 250 }).items || [];
  } catch (e) {
    parts.push('Liste des agendas illisible : ' + String(e.message).split('\n')[0] + '.');
  }
  var mine = items.filter(function (item) { return item.id === calendarId; })[0];
  parts.push(mine
    ? 'Cet agenda est dans sa liste (« ' + (mine.summaryOverride || mine.summary) + ' », rôle ' + mine.accessRole + ').'
    : "Cet agenda n'est PAS dans sa liste : il est supprimé, ou partagé avec un autre compte.");
  var configs = configCandidates().map(function (c) { return '« ' + (c.summaryOverride || c.summary) + ' » → ' + c.id; });
  parts.push('Agendas de config visibles par ce compte : ' + (configs.join(' ; ') || 'aucun') + '.');
  parts.push('Si ce n\'est pas le bon compte : ouvrez le Sheet dans une fenêtre de navigation privée ' +
    'connectée uniquement à ce compte, puis relancez (et réautorisez) le script.');
  return parts.join(' ');
}

/** Agendas de config visibles par le compte (marqueur de description, sinon nom). */
function configCandidates() {
  var items = Calendar.CalendarList.list({ showHidden: true, maxResults: 250 }).items || [];
  return items.filter(function (item) {
    var summary = item.summaryOverride || item.summary || '';
    return String(item.description || '').indexOf('familyplanner:config:v1') >= 0 ||
      (summary.indexOf('FamilyPlanner') === 0 && summary.indexOf(CONFIG_CALENDAR_NAME) >= 0);
  });
}

function setSetting(header, value) {
  var sheet = SpreadsheetApp.getActive().getSheetByName(SETTINGS_SHEET);
  var values = sheet.getRange(1, 1, sheet.getLastRow(), 1).getValues();
  for (var i = 0; i < values.length; i++) {
    if (values[i][0] === header) {
      sheet.getRange(i + 1, 2).setValue(value);
      return;
    }
  }
}

function resetSettings() {
  var ss = SpreadsheetApp.getActive();
  var sheet = ss.getSheetByName(SETTINGS_SHEET);
  if (sheet) { ss.deleteSheet(sheet); }
  readSettings();
}

function stampSync() {
  var ss = SpreadsheetApp.getActive();
  var sheet = ss.getSheetByName(SETTINGS_SHEET);
  var values = sheet.getRange(1, 1, sheet.getLastRow(), 2).getValues();
  for (var i = 0; i < values.length; i++) {
    if (values[i][0] === SYNC_HEADER.lastSync) {
      sheet.getRange(i + 1, 2).setValue(new Date());
      return;
    }
  }
}

// ---------------------------------------------------------------------------------------
// Lecture des agendas
// ---------------------------------------------------------------------------------------

function monthRange(yyyyMM) {
  var parts = yyyyMM.split('-');
  var year = parseInt(parts[0], 10);
  var month = parseInt(parts[1], 10);
  var tz = Session.getScriptTimeZone();
  return {
    start: new Date(year, month - 1, 1, 0, 0, 0),
    end: new Date(year, month, 1, 0, 0, 0),
    year: year,
    month: month,
    tz: tz
  };
}

/** Propriétés privées d'un événement, ou un objet vide. */
function privateProps(event) {
  return (event.extendedProperties && event.extendedProperties.private) || {};
}

function isAppEntry(event, entry) {
  var props = privateProps(event);
  return props[K_APP] === APP && props[K_ENTRY] === entry;
}

/**
 * Liste les événements d'un agenda (sans annulés), entre start et end s'ils sont donnés,
 * limités aux entrées de l'appli si appOnly. Requête calquée sur l'appli
 * (ConfigRepositoryImpl.loadConfig, listAppEvents) : aucun paramètre vide n'est envoyé.
 * En cas d'échec, nouvel essai avec la requête minimale, filtrée ici.
 */
function listEvents(calendarId, start, end, appOnly) {
  var options = { maxResults: 2500 };
  if (appOnly) { options.privateExtendedProperty = K_APP + '=' + APP; }
  if (start) { options.timeMin = start.toISOString(); }
  if (end) { options.timeMax = end.toISOString(); }
  var items;
  try {
    items = listAllPages(calendarId, options);
  } catch (first) {
    try {
      items = listAllPages(calendarId, { maxResults: 2500 }).filter(function (item) {
        return (!appOnly || privateProps(item)[K_APP] === APP) && overlaps(item, start, end);
      });
    } catch (error) {
      throw new Error(
        "Impossible de lire l'agenda « " + calendarId + " ». " +
        "Le compte Google du script doit avoir accès à tous les agendas de la famille " +
        "(config, membres, congés) — vérifiez les partages Google. Détail : " + first.message
      );
    }
  }
  return items.filter(function (item) { return item.status !== 'cancelled'; });
}

function listAllPages(calendarId, options) {
  var items = [];
  var pageToken = null;
  do {
    var query = {};
    Object.keys(options).forEach(function (k) { query[k] = options[k]; });
    if (pageToken) { query.pageToken = pageToken; }
    var page = Calendar.Events.list(calendarId, query);
    items = items.concat(page.items || []);
    pageToken = page.nextPageToken;
  } while (pageToken);
  return items;
}

/** L'événement chevauche-t-il [start, end[ ? Bornes absentes = pas de limite. */
function overlaps(event, start, end) {
  var from = event.start && (event.start.dateTime || event.start.date);
  var to = event.end && (event.end.dateTime || event.end.date) || from;
  if (!from) { return false; }
  if (end && new Date(from) >= end) { return false; }
  if (start && new Date(to) <= start) { return false; }
  return true;
}

/**
 * Comme listEvents, mais un agenda illisible n'interrompt pas la synchro : comme l'appli
 * (PlanningStore.loadMonth), on l'ignore et on le signale. Google répond « Not Found »
 * aussi bien pour un agenda supprimé que pour un agenda non partagé avec le compte.
 */
function listEventsOrWarn(calendarId, label, start, end, warnings, appOnly) {
  try {
    return listEvents(calendarId, start, end, appOnly);
  } catch (error) {
    var detail = String(error.message).split('Détail : ')[1] || error.message;
    warnings.push('• ' + label + ' — ' + calendarId + ' (' + String(detail).split('\n')[0] + ')');
    return null;
  }
}

/** Config décodée, sur le modèle de EventMapper.parseConfig. */
function loadConfig(configCalendarId) {
  var cfgEvents = listEvents(configCalendarId, null, null, true);
  var meta = null;
  var users = [];
  var calendars = [];
  var types = [];
  cfgEvents.forEach(function (event) {
    if (!privateProps(event)[K_APP]) { return; }
    var p = privateProps(event);
    if (p[K_ENTRY] === ENTRY_META && p['familyName'] && p['holidaysCalId']) {
      meta = {
        familyName: p['familyName'],
        holidaysCalId: p['holidaysCalId'],
        publicHolidaysCalId: p['publicHolidaysCalId'] || '',
        schoolZone: p['schoolZone'] || ''
      };
    } else if (p[K_ENTRY] === ENTRY_USER && p['userId'] && p['displayName']) {
      users.push({ userId: p['userId'], displayName: p['displayName'], email: (p['email'] || '').toLowerCase() });
    } else if (p[K_ENTRY] === ENTRY_CALENDAR && p['googleCalendarId'] && p['name']) {
      calendars.push({ googleCalendarId: p['googleCalendarId'], name: p['name'], color: isValidColor(p['color']) ? p['color'] : DEFAULT_COLOR });
    } else if (p[K_ENTRY] === ENTRY_TYPE && p['typeId'] && p['label']) {
      types.push({
        typeId: p['typeId'],
        label: p['label'],
        color: isValidColor(p['color']) ? p['color'] : DEFAULT_COLOR,
        active: p['active'] !== 'false',
        code: p['code'] || '',
        calendarId: p['calendarId'] || null
      });
    }
  });
  return { meta: meta, users: users, calendars: calendars, types: types };
}

function isValidColor(color) {
  return /^#[0-9a-fA-F]{6}$/.test(String(color || ''));
}

/**
 * Saisies du mois : { 'yyyy-MM-dd': { calendarId: { typeId, note } } }. Les agendas
 * illisibles sont marqués c.unreadable et listés dans warnings.
 */
function loadDayEvents(config, range, warnings) {
  var byDate = {};
  var seen = {};
  config.calendars.forEach(function (c) {
    var id = c.googleCalendarId;
    if (seen[id]) { c.unreadable = seen[id].unreadable; return; }
    seen[id] = c;
    var items = listEventsOrWarn(id, c.name, range.start, range.end, warnings, true);
    if (!items) { c.unreadable = true; return; }
    items.forEach(function (event) {
      if (!isAppEntry(event, ENTRY_DAY)) { return; }
      var date = allDayDate(event);
      if (!date) { return; }
      var props = privateProps(event);
      byDate[date] = byDate[date] || {};
      byDate[date][id] = {
        typeId: props['typeId'] || '',
        note: event.description || '',
        updatedBy: props['updatedBy'] || ''
      };
    });
  });
  return byDate;
}

/** Date locale d'un événement all-day au format yyyy-MM-dd, sinon null. */
function allDayDate(event) {
  if (event.start && event.start.date) { return String(event.start.date); }
  if (event.start && event.start.dateTime) {
    return Utilities.formatDate(new Date(event.start.dateTime), Session.getScriptTimeZone(), 'yyyy-MM-dd');
  }
  return null;
}

/** Congés collectifs + vacances scolaires + jour fériés du mois. */
function loadHolidays(settings, config, range, warnings) {
  var holidays = [];
  if (config.meta && config.meta.holidaysCalId) {
    (listEventsOrWarn(config.meta.holidaysCalId, 'Congés collectifs', range.start, range.end, warnings, true) || []).forEach(function (event) {
      if (!isAppEntry(event, ENTRY_HOLIDAY)) { return; }
      holidays.push({
        label: event.summary || 'Congé collectif',
        start: allDayDate(event),
        endInclusive: endInclusive(event),
        school: privateProps(event)['kind'] === KIND_SCHOOL
      });
    });
  }
  var publicId = settings.publicHolidaysCalId || (config.meta && config.meta.publicHolidaysCalId);
  if (publicId) {
    (listEventsOrWarn(publicId, 'Jours fériés', range.start, range.end, warnings) || []).forEach(function (event) {
      if (String(event.description || '').toLowerCase().indexOf('observance') >= 0) { return; }
      var start = allDayDate(event);
      if (start) { holidays.push({ label: event.summary || '', start: start, endInclusive: endInclusive(event), school: false }); }
    });
  }
  return holidays;
}

/** Dernier jour couvert : la fin Google est exclusive pour un all-day. */
function endInclusive(event) {
  var start = allDayDate(event);
  if (!start) { return null; }
  if (event.end && event.end.date) {
    return addDays(String(event.end.date), -1);
  }
  return start;
}

function addDays(yyyyMmDd, days) {
  var date = new Date(yyyyMmDd + 'T00:00:00');
  date.setDate(date.getDate() + days);
  return Utilities.formatDate(date, 'UTC', 'yyyy-MM-dd');
}

// ---------------------------------------------------------------------------------------
// Écriture de la feuille
// ---------------------------------------------------------------------------------------

function writeSheet(settings, config, range, events, holidays) {
  var ss = SpreadsheetApp.getActive();
  var sheetName = 'Mois ' + settings.month;
  var sheet = ss.getSheetByName(sheetName) || ss.insertSheet(sheetName);
  sheet.clear();
  sheet.clearFormats();

  var columns = config.calendars.map(function (c) { return c; });
  var typeById = {};
  config.types.forEach(function (t) { typeById[t.typeId] = t; });

  var daysInMonth = new Date(range.year, range.month, 0).getDate();
  var familyName = settings.familyName || (config.meta && config.meta.familyName) || '';

  // En-têtes : jour, date, férié/congé, un colonne par agenda membre.
  var header = ['Jour', 'Date', 'Spécial'];
  columns.forEach(function (c) { header.push(c.unreadable ? c.name + ' (inaccessible)' : c.name); });
  ensureCapacity(sheet, 1, header.length, 1);
  sheet.getRange(1, 1, 1, header.length).setValues([header])
    .setFontWeight('bold').setBackground('#f3f3f3');

  var monthNames = ['janvier', 'février', 'mars', 'avril', 'mai', 'juin',
    'juillet', 'août', 'septembre', 'octobre', 'novembre', 'décembre'];
  if (familyName) {
    sheet.getRange(1, 1).setValue(familyName + ' – ' + monthNames[range.month - 1] + ' ' + range.year);
  }

  var rows = [];
  for (var day = 1; day <= daysInMonth; day++) {
    var dateStr = settings.month + '-' + ('0' + day).slice(-2);
    var special = holidayLabelFor(holidays, dateStr);
    var row = [
      day,
      dateStr,
      special.label
    ];
    columns.forEach(function (c) {
      var entry = events[dateStr] && events[dateStr][c.googleCalendarId];
      row.push(cellText(entry, typeById, settings));
    });
    rows.push({ row: row, special: special });
  }

  ensureCapacity(sheet, 2, header.length, rows.length);
  sheet.getRange(2, 1, rows.length, header.length).setValues(rows.map(function (r) { return r.row; }));

  // Couleurs : type par cellule, fond grisé pour les week-ends et jours spéciaux.
  rows.forEach(function (r, rowIndex) {
    var date = new Date(r.row[1] + 'T00:00:00');
    var weekend = date.getDay() === 0 || date.getDay() === 6;
    columns.forEach(function (c, colIndex) {
      var cell = sheet.getRange(rowIndex + 2, 4 + colIndex);
      var entry = events[r.row[1]] && events[r.row[1]][c.googleCalendarId];
      if (entry && typeById[entry.typeId]) {
        cell.setBackground(typeById[entry.typeId].color).setFontColor('#ffffff');
      } else if (weekend || r.special.label) {
        cell.setBackground('#f0f0f0');
      }
    });
    if (weekend || r.special.label) {
      sheet.getRange(rowIndex + 2, 1, 1, 3).setBackground('#f0f0f0');
    }
  });

  // Légende des types actifs.
  var legendRow = rows.length + 3;
  var activeTypes = config.types.filter(function (t) { return t.active; });
  ensureCapacity(sheet, legendRow, 2, activeTypes.length + 1);
  sheet.getRange(legendRow, 1, 1, 2).setValues([['Légende', '']]).setFontWeight('bold');
  activeTypes.forEach(function (t, i) {
    var label = settings.showCodes && t.code ? t.code + ' – ' + t.label : t.label;
    sheet.getRange(legendRow + 1 + i, 1).setValue(label);
    sheet.getRange(legendRow + 1 + i, 2).setBackground(t.color);
  });

  sheet.setColumnWidth(1, 120);
  sheet.setColumnWidth(2, 90);
  sheet.setColumnWidth(3, 180);
  sheet.setFrozenRows(1);
  sheet.setFrozenColumns(2);
}

/** Libellé « spécial » d'une date : jour férié, vacances scolaires ou congé collectif. */
function holidayLabelFor(holidays, dateStr) {
  var labels = [];
  holidays.forEach(function (h) {
    if (!h.start) { return; }
    var end = h.endInclusive || h.start;
    if (dateStr >= h.start && dateStr <= end) {
      labels.push(h.school ? '🎖 ' + h.label : h.label);
    }
  });
  return { label: labels.join(' · ') };
}

/** Texte d'une cellule saisie : libellé (ou code) du type, plus la note éventuelle. */
function cellText(entry, typeById, settings) {
  if (!entry) { return ''; }
  var type = typeById[entry.typeId];
  var label = type ? type.label : entry.typeId;
  if (settings.showCodes && type && type.code) { label = type.code + ' – ' + type.label; }
  if (settings.showNotes && entry.note) { label += '\n' + entry.note; }
  return label;
}

/** Agrandit la feuille au besoin avant une écriture en bloc. */
function ensureCapacity(sheet, row, numColumns, numRows) {
  var neededRows = row + (numRows || 1) - 1;
  if (sheet.getMaxRows() < neededRows) {
    sheet.insertRowsAfter(sheet.getMaxRows(), neededRows - sheet.getMaxRows());
  }
  if (sheet.getMaxColumns() < numColumns) {
    sheet.insertColumnsAfter(sheet.getMaxColumns(), numColumns - sheet.getMaxColumns());
  }
}
