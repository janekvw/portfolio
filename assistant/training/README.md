# Gemma 270M-proeven

## Nieuw: begrippenlijst, profiel en publieke projecten bijtrainen

Gebruik **`gemma_glossary_training.ipynb`** voor de door de gebruiker gevraagde
vervolgproef. `gemma_experiment.ipynb` is de eerste, historische proef;
`gemma_grounded.ipynb` is de tweede bron-gerichte proef zonder training.

Open het nieuwe bestand in Colab, herstart de sessie als een oud model nog geladen
is, kies een gratis T4-GPU en voer alle cellen uit. Het pakket zit in het notebook.
Vul het Read-token afgeschermd in wanneer daarom gevraagd wordt.

Deze versie bevat 114 korte Nederlandstalige/Engelstalige trainingsvoorbeelden,
8 korte technische definities en 30 aparte ontwikkelvragen. Het aantal kan wijzigen
wanneer de publieke projectinhoud verandert. Persoonlijke achtergrond, echte
publieke projecten, projecttechnologieën en pagina's horen er allemaal bij.
De actuele momentopname bevat één publiek project in beide talen: Personal website.
De API levert hiervoor Java, Spring Boot, Vue en PostgreSQL; ontbrekende uitdaging,
aanpak of resultaat worden niet verzonnen. Dit is een momentopname van de publieke
API, geen toegang tot CMS, SMTP-instellingen of bezoekersberichten.

De vergelijking heeft vier fasen:

1. Origineel model zonder definities.
2. Origineel model met alleen de bij de vraag passende definities.
3. Na één LoRA-epoch zonder definities.
4. Na dezelfde training met definities.

Alle vier gebruiken dezelfde evaluatievragen, websitebronnen, modelrevisie en
decodeerinstellingen. Er zijn in deze proef geen navigatie-bypasses, bronfallbacks
of verborgen antwoordvervangingen. De definities helpen woorden uitleggen en
gelden niet als bewijs over Janek. Trainingsvoorbeelden met ontbrekend bewijs
moeten ook mét een definitie weigeren. Geen echte contactgegevens worden in
trainingsgewichten vastgelegd. De evaluatievragen worden niet aan de trainer
gevoerd. Het zijn deels al bekende, deels nieuwe agentgeschreven ontwikkelvragen,
geen onafhankelijke benchmark.

De training gebruikt het oorspronkelijke Gemma 270M, LoRA-rank 4, één epoch en
leersnelheid 0.00002. Die instellingen zijn conservatiever dan de afgekeurde eerste
proef; het resultaat is nog onbekend. Trefwoordchecks, aantallen lege/afgebroken
antwoorden en herhalingsaantallen zijn hulpmiddelen voor handmatige beoordeling.
Controleer afzonderlijk de betekenis van databases, frameworkvragen, correcte
projectdetails en paden, weigeringen bij ontbrekende informatie, en beide talen.
Een hogere score of lagere training loss bewijst geen verbetering. Er wordt niets
naar Hugging Face geüpload en de websitechat wordt niet automatisch vervangen.

Opnieuw maken na websitewijzigingen (Spring moet draaien):

```powershell
python assistant/training/prepare_glossary.py --refresh-public-projects
python assistant/training/test_glossary.py
```

Zonder `--refresh-public-projects` wordt de laatste lokale publieke momentopname
gebruikt. De Colab-kopie leest nooit vanzelf wijzigingen op de website in.
Definities en hun officiële bronnen staan in `glossary.json`, waaronder
[PostgreSQL](https://www.postgresql.org/docs/18/tutorial-concepts.html),
[Redis](https://redis.io/docs/latest/develop/get-started/data-store/) en
[Laravel](https://laravel.com/docs/12.x/queues).
Zes lichte controles voor dit notebook slagen; de volledige vierfasen-resultaten
uit Colab moeten nog worden beoordeeld (zie de hieronder gemelde gedeeltelijke run).

### Waarschuwingen uit de uitgevoerde Colab-run

De gebruiker meldde een afgeronde training (29 stappen), beide basismetingen op
15/30 trefwoordchecks en de nameting zonder begrippenlijst op 14/30. De vierde
meting en volledige antwoorden zijn nog niet beoordeeld. Deze checks zijn geen
nauwkeurigheidspercentages en de daling van training loss bewijst geen verbetering.

De extra 401 ontstond bij PEFTs automatische controle of embedding-gewichten
moeten worden opgeslagen. Het oorspronkelijke model/tokenizer-downloadpad kreeg
wel expliciet een token; de extra opslagcontrole gebruikte standaard Hub-auth.
In deze q/v-LoRA-proef blijven tokenizer en embeddings ongewijzigd. Export gebruikt
nu expliciet `save_embedding_layers=False`, met controles die stoppen als de
tokenizerlengte of embeddinggrootte verandert of andere gewichten trainbaar zijn.
De oorspronkelijke modelrevisie wordt in de adapterconfiguratie vastgelegd.
Er worden geen warnings onderdrukt en geen tokens naar disk opgeslagen.
Zie [PEFT 0.17.1-opslagcode](https://github.com/huggingface/peft/blob/v0.17.1/src/peft/utils/save_and_load.py).

`torch_dtype` is vervangen door `dtype`. Een kopie van de generatieconfiguratie
behoudt de model-stoptekens en zet ongebruikte samplinginstellingen op hun neutrale
stand bij greedy decoding. De gekozen decodeermethode blijft ongewijzigd. Deze
configuratie slaagt in `GenerationConfig.validate(strict=True)` met Transformers
4.57.1; er is geen PyTorch of model geladen voor die controle. Vier aanvullende
runtime/exportcontroles en de bestaande 24 lichte controles slagen (28 totaal).
Echte PEFT-adapterexport en herladen op een GPU zijn met de aangepaste code nog
niet uitgevoerd. De huidige Colab-run kan afronden; opnieuw trainen alleen om
deze waarschuwingen te verwijderen is niet nodig.

## Gebruik nu de proef zonder bijtraining

De door de gebruiker uitgevoerde eerste Colab-proef gaf na LoRA-training vrijwel
steeds een algemene introductie, ook bij vragen over Redis, databases en navigatie.
De baseline antwoordde gerichter, maar verzon onder andere een e-mailadres. De
adapter is daarom afgekeurd. Gebruik hem niet voor de websitechat.

De tweede, bron-gerichte Colab-proef leverde opnieuw lege, onjuiste en nietszeggende
modelantwoorden op. Gemma 270M is daarmee niet geschikt bevonden voor deze chat.
De bron was wel beschikbaar: dit was geen bewijs van ontbrekende websitegegevens.
De onderstaande wijzigingen verbeteren de afhandeling, niet de taalvaardigheid.

Open **`gemma_grounded.ipynb`** in Colab, kies een gratis T4-GPU en voer alle cellen
uit. Herstart eerst de runtime als het vorige model/adapter nog in geheugen staat.
Vul het Read-token weer in het afgeschermde veld in. Er is geen losse upload nodig.
Dit notebook **traint niets** en laadt alleen het oorspronkelijke Gemma-model.

De proef vergelijkt brede context met maximaal twee relevante bronnen en simpele
uitvoercontroles. Beide fasen gebruiken dezelfde kennis, vragen en decodeerinstellingen.
De kennis bestaat uit vijf goedgekeurde publieke chatfeiten en vier publieke
routebeschrijvingen; de proef leest geen CMS, contactberichten of bezoekerslogs.
Vragen naar persoonsgegevens zonder expliciet gepubliceerde waarde en andere
vragen zonder bron slaan de modelaanroep over in de gerichte fase. Een publiek
e-mailadres of een gepubliceerde geboortedatum mag juist wel worden beantwoord.
Een label in een bezoekersformulier telt niet als Janeks publieke e-mailadres.
Deze waarden moeten met hun publieke bron in `public_fields` staan en werkelijk
voorkomen in de bronkopie. Uitvoer met een oud of verzonnen e-mailadres wordt
afgewezen zodra de ingelezen bron alleen nog het nieuwe adres bevat.
Bekende paginavragen krijgen rechtstreeks hun publieke pad, zonder modelaanroep
(`mode: navigation`). Afgekeurde uitvoer met beschikbare bronnen krijgt de
gepubliceerde brontekst (`mode: source`). Alleen zonder passende bron verschijnt
"Die vraag kan ik niet beantwoorden." / "I cannot answer that question."
De ruwe mislukte modeltekst blijft in het verslag. Bron- en navigatieantwoorden
tellen niet als geslaagde modelantwoorden. Nieuwe foutcontroles gebruiken de
door de gebruiker aangeleverde voorbeelden; dit is regressiedekking, geen
onafhankelijke beoordeling van generatieve nauwkeurigheid.

Het verslag bewaart ruwe én getoonde antwoorden, bronnen, weigeringen, looptijd en
afgebroken uitvoer. De 24 vragen bevatten de 12 al geziene vragen en 12 nieuwe
agentgeschreven varianten. Dit is ontwikkelbewijs, geen onafhankelijke benchmark.
Trefwoordchecks detecteren geen semantische fouten zoals ontkenningen of onjuiste
verbanden. Ook een antwoord dat door de controles komt moet handmatig op waarheid,
relevantie en taal beoordeeld worden. Geen garantie op accurate antwoorden.

Opnieuw bouwen: `python assistant/training/prepare_grounded.py`.
Lichte controles: `python assistant/training/test_grounded.py`.
Twaalf lichte controles slagen, inclusief de aangeleverde lege en irrelevante
antwoorden en navigatie zonder modelaanroep. Geen nieuwe modelproef is uitgevoerd;
de eerder gedeelde Colab-uitvoer is de aanleiding. Meer proeven met dezelfde
270M-prompts zijn geen vervanging voor een beter geschikt taalmodel.
De huidige websitechat is niet vervangen.

### Actuele gegevens versus bijtraining

Dit notebook leest de ingebouwde bronmomentopname, niet de live website. Bouw en
upload het opnieuw na een bronwijziging. De uiteindelijke website-integratie moet
bij publicatie/wijziging/verwijdering de bronindex of cache verversen en per vraag
de actuele gepubliceerde inhoud ophalen. Dat is nog niet geïmplementeerd.
Persoonsgegevens worden niet in modelgewichten getraind. Een test met een gewijzigd
bronadres controleert dat het nieuwe adres kan worden gebruikt en het oude wordt
afgewezen zonder bijtraining; dat bewijst nog geen live cache-invalidation.

## Historische LoRA-proef (afgekeurde adapter)

De bestaande MiniLM-chat blijft werken. Deze proef meet een echt generatief model
en traint daarna een LoRA-adapter; hij koppelt nog niets aan de website.

## Token lokaal bewaren

Zet `HF_TOKEN=` in `.env.local` in de projectroot en vul achter het gelijkteken
je nieuwe Read-token in. Dit bestand is uitgesloten van Git, Docker-buildcontext
en het Colab-uploadpakket. De trainingshelper leest vanuit de projectroot eerst
de omgevingsvariabele `HF_TOKEN`, daarna `.env.local`. Alleen deze sleutel wordt
gelezen; andere waarden worden niet geëvalueerd of geëxporteerd. Het bestand
wordt niet automatisch door Spring of Colab ingelezen.

Zo kan lokaal modeltoegang worden gebruikt zonder het token in chat te delen.
De CUDA/RAM-beperkingen voor lokale training blijven gelden. Voor Colab gebruik
je het afgeschermde veld hieronder; upload geen `.env.local` naar het notebook.

## Uitvoeren zonder token in de chat

1. Accepteer de voorwaarden van
   [google/gemma-3-270m-it](https://huggingface.co/google/gemma-3-270m-it).
   Maak op hetzelfde account een **Read**-token. Deel het niet in chat, code of Git.
2. Open [Google Colab](https://colab.research.google.com/), kies **Upload notebook**
   en selecteer `assistant/training/gemma_experiment.ipynb` uit dit project.
   Kies **Runtime → Change runtime type → T4 GPU** op het gratis abonnement.
   Beschikbaarheid is niet gegarandeerd; deze proef koopt geen rekenkracht.
3. Voer de cellen op volgorde uit. De publieke dataset en trainingscode zijn al
   in het notebook opgenomen; een tweede upload is niet nodig. Vul je nieuwe token pas bij stap 3
   in het afgeschermde veld in. Er wordt geen `login()` uitgevoerd en het token
   wordt niet naar schijf geschreven of bij de adapter opgeslagen.
4. Bekijk de antwoorden en download `gemma-result.zip`. Het pakket bevat de
   adapter, tokenizer en verslagen voor en na de training, zonder token.

Alleen het notebook met publieke trainingsdata gaat naar de Colab-runtime. Geen repository,
CMS-inhoud, contactberichten, bezoekersgesprekken of geheime instellingen worden
meegenomen. Stop de Colab-runtime na de proef.

## Dataset en grenzen

`python assistant/training/prepare.py` bouwt het uploadpakket opnieuw uit zeven
expliciet gekozen publieke velden per taal en de publieke navigatiepaden.
`manifest.json` bevat SHA-256-bronvingerafdrukken. Het resultaat is 70 synthetische
tweetalige trainingsvoorbeelden en 12 apart geschreven evaluatievragen. Dit is
een kleine startset, geen volledige websitecrawl of onafhankelijk benchmark.
CMS-projecten en journalartikelen worden in deze eerste proef niet ingelezen.
De antwoorden zijn publieke tekst met eenvoudige omzettingen naar de derde persoon.

De adapter leert antwoorden formuleren met website-informatie in de prompt.
De evaluatievragen worden niet aan de trainer gevoerd en niet gebruikt om
automatisch hyperparameters te kiezen. Trefwoordchecks zijn slechts een grove
screening: lees alle antwoorden op taal, verzonnen details en correcte weigeringen.
Een hogere score bewijst niet dat de chat betrouwbaar is.

Het model en de revisie staan vast in `train.py`. Training gebruikt een CUDA-GPU,
float32 en LoRA op q/v-projecties; CPU-training is bewust uitgeschakeld. Het
resultaat is een adapter, nog geen zelfstandig gequantiseerd Docker-model.
GPU-geheugen zegt niets over het RAM-gebruik of de snelheid op onze CPU-server.

## Huidige controle

Lokale datasetopbouw en zes lichte datacontroles zijn uitgevoerd. Lokaal is geen
model gedownload of getraind. De gebruiker heeft de Colab-proef uitgevoerd; de
gedeelde uitvoer leidde tot afkeuring van de adapter. De lokale pc had minder dan 3 GiB vrij RAM
en gebruikt een AMD-GPU, terwijl dit trainingspad CUDA vereist.

Bronnen: [Google over Gemma 270M](https://developers.googleblog.com/introducing-gemma-3-270m/),
[Googles trainingsvoorbeeld](https://developers.googleblog.com/own-your-ai-fine-tune-gemma-3-270m-for-on-device/).
