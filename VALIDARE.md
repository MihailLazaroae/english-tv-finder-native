# English TV Finder Native 4.0 — audit și validare

Bază de audit: `7ce2f8a9e6d30450c2a47d0b82e5b6f6ac0437be`, ramura `english-tv-native-40-alpha`. Sursa importată este o aplicație Java cu WebView și Vosk 0.3.75. Fluxul de date este WebView → Android AudioPlaybackCapture → AudioRecord → Vosk → suprapunere text. Android solicită consimțământ MediaProjection. Captura cere numai UID-ul aplicației și utilizări media sau joc. Nu este configurată o sursă de microfon. Paginile WebView pot comunica separat cu furnizorii lor.

## Audit

- Captura Android respectă politica pistei și a aplicației, profilul de utilizator și permisiunea de sistem. Liniștea, o pistă exclusă de politică și rutarea WebView prin alt UID pot produce rezultate asemănătoare.
- Versiunea importată înregistra receptorul de subtitrări fără o permisiune de semnătură pe Android 10–12. Patch-ul restricționează expeditorii și destinatarii și identifică sesiunea de captură.
- Vosk extrage într-un director privat, cu verificare a căilor. Scriptul verifică integritatea ZIP cu unzip, dar lipsește o sumă criptografică fixată dintr-o sursă de încredere. Rămân de verificat inițializarea JNA/Vosk și alinierea bibliotecilor pe dispozitive cu pagini de 16 KB.
- Media3 poate reda HLS/DASH oficiale atunci când radiodifuzorul publică un endpoint compatibil. Paginile din catalog sunt pagini web și trebuie verificate individual înainte de introducerea unor URL-uri directe. Redarea externă nu este capturată de filtrul UID. DRM și politicile de captare trebuie respectate.
- Căutarea caută în numele catalogului. Filtrul selectează favoritele salvate local. Stilul caption persistă local și oferă dimensiune, poziție și contrast. Aceste schimbări au fost inspectate static.

## Motoare locale

| Motor | Latență estimată relativ | Resurse / integrare | Decizie provizorie |
|---|---|---|---|
| Vosk small en-US | Rezultate parțiale naturale pentru streaming | Model compact, deja integrat, precizie dependentă de accente și zgomot | Bază de măsurare |
| Sherpa-ONNX streaming Zipformer | Streaming proiectat pentru actualizări parțiale | Costul CPU și RAM depinde de model și cuantizare, necesită integrare și verificarea ABI | Primul candidat la comparație |
| Whisper.cpp tiny.en / base.en | Ferestre de inferență, cu întârziere dependentă de procesor și dimensiunea ferestrei | Modele cuantizate disponibile, cost de inferență care trebuie măsurat | Candidat de precizie |
| Android SpeechRecognizer on-device | Depinde de modelul și serviciul instalat | Compatibilitatea audio injectat și disponibilitatea modelului variază pe dispozitive | Candidat secundar |

Selecția finală cere aceleași mostre engleze pentru toate motoarele, WER, latență mediană și p95 de la reperul audio la afișare, CPU, memorie și temperatură. Valorile relative sunt ipoteze tehnice. Nu există benchmark executat.

## Dovezi și limite

- Analiză statică a sursei, parsare XML a manifestului și verificare `bash -n` a scriptului modelului.
- Rularea [46988246166](https://github.com/MihailLazaroae/terra1/actions/runs/46988246166) a fost declanșată și marcată `skipped`. Nu a executat compilarea, lint sau testarea.
- Workflow-ul include acum un test de instalare, lansare și prezență a controlului CC pe un emulator Android 16. Testul de pornire nu constituie validare a redării sau a transcrierii.
- Niciun APK de distribuție, certificat de producție sau link direct nu a fost validat. Pentru actualizări trebuie stabilit un certificat persistent și un canal HTTPS cu acces autorizat. Android acceptă actualizări normale cu același pachet și certificat și un versionCode crescător. Revenirea cu păstrarea datelor necesită republicarea sursei precedente într-un APK cu versionCode mai mare, semnat cu același certificat. Un APK vechi instalat după dezinstalare poate pierde preferințele.
- Pentru acceptanță, înregistrează pornirea unui post englez, starea CC OFF/ON/OFF, textul generat dintr-o replică identificabilă care nu apare în subtitrările furnizorului, fullscreen, ambele orientări și 30 de minute de redare. Măsoară fiecare reper de rostire față de prima afișare corespunzătoare și raportează mediană, p95 și maxim. Verifică și oprirea la schimbarea postului sau revocarea capturii.

## Matrice a catalogului la data auditului

Toate rândurile provin din catalogul static importat. Starea de redare și captură este nevalidată pentru fiecare post. Un portal editorial nu a fost confirmat drept canal live englez continuu.

| Sursă | Tip de intrare din catalog | Redare | Captură |
|---|---|---|---|
| France 24 English | Pagină live | Netestată | Netestată |
| Al Jazeera English | Pagină live | Netestată | Netestată |
| DW English | Pagină live | Netestată | Netestată |
| Sky News | Pagină live | Netestată | Netestată |
| Euronews English | Pagină live | Netestată | Netestată |
| CBS News | Pagină live | Netestată | Netestată |
| ABC News Live | Pagină live | Netestată | Netestată |
| NBC News NOW | Portalul canalului | Netestată | Netestată |
| TRT World | Pagină live | Netestată | Netestată |
| NHK World-Japan | Pagină live | Netestată | Netestată |
| Bloomberg | Pagină live | Netestată | Netestată |
| NASA+ | Portal video | Netestată | Netestată |
| UN Web TV | Portal video | Netestată | Netestată |
| PBS NewsHour | Portal editorial | Netestată | Netestată |
| ARTE English | Portal editorial | Netestată | Netestată |
