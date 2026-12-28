package dev.ambient.launcher;

import android.content.Context;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Interface language: the texts in the code are in English and act as keys; with "it" the
 * translation below is used. A text without a translation stays in English.
 */
final class L {
    private L() {}

    private static volatile boolean it;

    static void load(Context c) { it = "it".equals(Prefs.lang(c)); }

    static Locale locale() { return it ? Locale.ITALY : Locale.UK; }

    static String t(String en) {
        if (!it) return en;
        String s = IT.get(en);
        return s == null ? en : s;
    }

    private static final Map<String, String> IT = new HashMap<>();
    static {
        IT.put("Can't open ", "Non riesco ad aprire ");
        IT.put("Roboto Thin (default)", "Roboto Thin (attuale)");
        IT.put("Clock font", "Font dell'orologio");
        IT.put("OK to choose  ·  Back to close", "OK per scegliere  ·  Indietro per chiudere");
        IT.put("  ·  in use", "  ·  in uso");
        IT.put("Turning off later, at ", "Spegnimento rimandato alle ");
        IT.put("None", "Nessuna");
        IT.put("Open Ambient", "Apri Ambient");
        IT.put("Status panel", "Pannello stato");
        IT.put("Open ", "Apri ");
        IT.put("TV turns off in ", "La TV si spegne tra ");
        IT.put("Press any key to postpone by ", "Premi un tasto qualsiasi per rimandare di ");
        IT.put(" minutes", " minuti");
        IT.put("Nothing playing", "Niente in riproduzione");
        IT.put("Word of the day", "Parola del giorno");
        IT.put("Settings", "Impostazioni");
        IT.put("Keys", "Tasti");
        IT.put("All apps", "Tutte le app");
        IT.put("No apps", "Nessuna app");
        IT.put("Off at ", "Spegne alle ");
        IT.put(" free", " liberi");
        IT.put("Not connected", "Non connessa");
        IT.put("Rain around ", "Pioggia verso le ");
        IT.put("Remote keys", "Tasti del telecomando");
        IT.put("Press a key on the remote and choose what it does. ", "Premi un tasto del telecomando e scegli cosa deve fare. ");
        IT.put("Arrows, OK, Back, volume and power keep working as usual.", "Frecce, OK, Indietro, volume e accensione restano normali.");
        IT.put("Assigned", "Assegnati");
        IT.put("Close", "Chiudi");
        IT.put("Service is off: run install.ps1 on your PC", "Servizio non attivo: esegui install.ps1 dal PC");
        IT.put("Listening: press a key on the remote", "In ascolto: premi un tasto del telecomando");
        IT.put("Home key: Ambient", "Tasto Home: Ambient");
        IT.put("Home key: Amazon", "Tasto Home: Amazon");
        IT.put("No keys assigned.", "Nessun tasto assegnato.");
        IT.put("You pressed: ", "Hai premuto: ");
        IT.put("Received ", "Arriva ");
        IT.put("), but it can't be remapped while the service is off", "), ma senza servizio non posso rimapparlo");
        IT.put("None (normal behaviour)", "Nessuna (comportamento normale)");
        IT.put("Play / Pause", "Play / Pausa");
        IT.put("Rewind", "Riavvolgi");
        IT.put("Fast forward", "Avanti veloce");
        IT.put("Guide", "Guida");
        IT.put("Subtitles", "Sottotitoli");
        IT.put("Search", "Ricerca");
        IT.put("Red", "Rosso");
        IT.put("Green", "Verde");
        IT.put("Yellow", "Giallo");
        IT.put("Blue", "Blu");
        IT.put("Key ", "Tasto ");
        IT.put("NOW PLAYING", "IN ASCOLTO");
        IT.put("PAUSED", "IN PAUSA");
        IT.put("Good morning", "Buongiorno");
        IT.put("Good afternoon", "Buon pomeriggio");
        IT.put("Good evening", "Buonasera");
        IT.put("Open Spotify", "Apri Spotify");
        IT.put("Spotify not connected", "Spotify non collegato");
        IT.put("On your PC: python spotify-login.py", "Dal PC: python spotify-login.py");
        IT.put("One moment...", "Un attimo...");
        IT.put("Spotify refused the command (needs Premium and an active device)", "Spotify non ha accettato il comando (serve Premium e un dispositivo attivo)");
        IT.put("Spotify request limit reached: back at ", "Limite di richieste Spotify raggiunto: riprovo alle ");
        IT.put("Can't reach Spotify", "Spotify non raggiungibile");
        IT.put("Press play to resume on the TV", "Premi play per riprendere sulla TV");
        IT.put("now playing", "in ascolto");
        IT.put("paused", "in pausa");
        IT.put("Network", "Rete");
        IT.put("Apps", "Applicazioni");
        IT.put("Remotes and Bluetooth", "Telecomandi e Bluetooth");
        IT.put("My Fire TV", "La mia Fire TV");
        IT.put("Display and sound, account, preferences", "Schermo e audio, account, preferenze");
        IT.put("All settings", "Tutte le impostazioni");
        IT.put("These open in Amazon's page: Ambient leaves it alone for 10 minutes.", "Si aprono nella pagina Amazon: per 10 minuti Ambient non la chiude.");
        IT.put("This section doesn't open on this model", "Questa sezione non si apre su questo modello");
        IT.put("SLEEP TIMER", "TIMER DI SPEGNIMENTO");
        IT.put("Start", "Avvia");
        IT.put("Cancel timer", "Annulla timer");
        IT.put("◀ ▶  change time      OK  start      Back  close", "◀ ▶  cambia durata      OK  avvia      Indietro  chiudi");
        IT.put("Stick and TV turn off at ", "Stick e TV si spengono alle ");
        IT.put("Active: turning off at ", "Attivo: spegnimento alle ");
        IT.put("  ·  in ", "  ·  tra ");
        IT.put("No timer set", "Nessun timer attivo");
        IT.put("Turning off at ", "Spegnimento alle ");
        IT.put("Dim light: ", "Luce tenue: ");
        IT.put("low", "leggera");
        IT.put("medium", "media");
        IT.put("high", "forte");
        IT.put("Advertisement", "Pubblicita");
        IT.put("Status", "Stato");
        IT.put("Back to close", "Indietro per chiudere");
        IT.put("Memory", "Memoria");
        IT.put("Used by", "Chi la usa");
        IT.put("System", "Sistema");
        IT.put("Free memory", "Libera memoria");
        IT.put("Amazon home", "Home Amazon");
        IT.put("of ", "su ");
        IT.put("Loading…", "Caricamento…");
        IT.put("List unavailable: run install.ps1 to grant permissions.", "Elenco non disponibile: esegui install.ps1 per i permessi.");
        IT.put("On for ", "Accesa da ");
        IT.put("Free space ", "Spazio libero ");
        IT.put(" of ", " su ");
        IT.put("Link ", "Collegamento ");
        IT.put(" on port ", " su porta ");
        IT.put("ADB debugging on", "Debug ADB attivo");
        IT.put("ADB debugging off", "Debug ADB spento");
        IT.put(" (service)", " (servizio)");
        IT.put("Freeing…", "Libero…");
        IT.put("Freed ", "Liberati ");
        IT.put("Nothing to free", "Niente da liberare");
        IT.put("Sunrise ", "Alba ");
        IT.put("Sunset ", "Tramonto ");
        IT.put("wired", "via cavo");
        IT.put("Wi-Fi excellent", "Wi-Fi ottimo");
        IT.put("Wi-Fi good", "Wi-Fi buono");
        IT.put("Wi-Fi fair", "Wi-Fi discreto");
        IT.put("Wi-Fi weak", "Wi-Fi debole");
        IT.put("Today", "Oggi");
        IT.put("Clear", "Sereno");
        IT.put("Mostly clear", "Quasi sereno");
        IT.put("Partly cloudy", "Poco nuvoloso");
        IT.put("Cloudy", "Nuvoloso");
        IT.put("Fog", "Nebbia");
        IT.put("Drizzle", "Pioviggine");
        IT.put("Heavy rain", "Pioggia forte");
        IT.put("Rain", "Pioggia");
        IT.put("Snow", "Neve");
        IT.put("Showers", "Rovesci");
        IT.put("Thunderstorm", "Temporale");
        IT.put("Changeable", "Variabile");
        IT.put("Loading weather…", "Meteo in arrivo…");
        IT.put("  ·  updated at ", "  ·  aggiornato alle ");
        IT.put("Feels like ", "Percepita ");
        IT.put("°  ·  Humidity ", "°  ·  Umidità ");
        IT.put("%  ·  Wind ", "%  ·  Vento ");
        IT.put("Rain likely around ", "Pioggia probabile verso le ");
        IT.put("Next hours", "Prossime ore");
        IT.put("Next days", "Prossimi giorni");
        IT.put("Data by Open-Meteo      OK  close", "Dati Open-Meteo      OK  chiudi");
        IT.put("Word list not found", "Elenco delle parole non trovato");
        IT.put("today", "oggi");
        IT.put("yesterday", "ieri");
        IT.put("tomorrow", "domani");
        IT.put("Word of the day  ·  ", "Parola del giorno  ·  ");
        IT.put("◀ ▶  other days      OK  close", "◀ ▶  altri giorni      OK  chiudi");
    }
}
