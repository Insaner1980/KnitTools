# KnitToolsin suljetun testauksen korjaukset 4.12.2026

## Muutokset

1. Istunnon palautus näyttää vahvistuksen jälkeisen laskurimuutoksen etumerkillä ja piilottaa nollan. Ohitustoiminnon selite kertoo, että vahvistettu aika ja edistyminen tallentuvat ja projektin nykyinen lukema säilyy. Lopetusikkuna, historia ja Insights erottavat lukeman ja muutoksen myös projektin yksikön vaihtamisen jälkeen.
2. Projektin ja kirjaston gallerioissa sekä kuvankatselimessa näkyy ensisijaisesti tallennettu kuvateksti. Nimetön kuva näyttää tallennetun lukeman, jos se poikkeaa nollasta. Muuten näkyy vain päivämäärä. Projektigalleria näyttää avatun projektin nimen.
3. Toistosäädin voi käyttää koko laskurille varattua leveyttä. Laskurin korkeus ottaa huomioon myös säätimen rivittymisen. Espanjan jäljellä oleva määrä käyttää muotoa «Por hacer».
4. Insights jakaa teeman kahdeksan projektiväriä koko projektilistan perusteella. Suodatin, pinottu kaavio, päiväruudukko ja ajankäytön erittely käyttävät samaa jakoa.
5. Lankavalitsin, projektin lankayhteenveto ja My Yarn näyttävät värin muodossa «Forest Moss #318». My Yarn lisää myös värjäyserän, kun se on annettu. Tallennetut ohjeet ja uuden ohjeen lisäystoiminnot saivat omat otsikkonsa.
6. Englanninkieliset otsikot ja toiminnot käyttävät virkkeen kirjainkokoa. Kolmen jäljellä olevan kokeilupäivän otsikosta poistettiin loppupiste kaikilla 12 kielellä. Pro-kehotteessa hinta säilyi omalla korostetulla rivillään, jotta normaalihinnan ja määräaikaisen julkaisuhinnan tunnistaa heti. Pixelillä käytettiin testitarjouksia.

## Varmennus

Debug-yksikkötestejä läpäisi 2 980. Kaksi vain onboarding-esikatseluversiolle määriteltyä testiä ohitettiin. Sarjaan sisältyivät muun muassa 24 aktiivisen istunnon tallennustestiä, historiallisen laskentayksikön vaihto sekä molempien väripalettien kontrastitarkistukset.

Fyysisellä Pixel 9:llä kaikki 10 kohdennettua käyttöliittymätestiä läpäisivät viimeisen ajon. Palautusikkunassa tarkistettiin +1, −1 ja 0. Molempien gallerioiden ja katselimen kuvatekstit, projektin vaihto, lankatiedot sekä ohjevalitsimen tyhjä ja täytetty tila tarkistettiin. Toistosäädin pysyi yhdellä rivillä saksaksi, espanjaksi, ranskaksi, italiaksi, norjan bokmåliksi ja ruotsiksi aktiivisen istunnon aikana. Lopetus ja kumoaminen näkyivät ilman vieritystä. Espanjan määrät 1 ja 36 mahtuivat projektikorttiin ja laskuriin. Espanjan testi läpäisi myös erillisen ajon puhelimen omalla 115 prosentin tekstikoolla.

Insightsin projektitunnisteet 1 ja 9 käyttivät eri värejä kummassakin teemassa. Näytöltä luetut värit vastasivat teeman vertailusävyjä suodattimessa, pinotussa kaaviossa, päiväruudukossa ja ajankäytön erittelyssä. Pro-kehotteen normaalihinta, julkaisutarjous, kokeiluehdot, olemassa olevan sisällön säilyminen, lataustila ja puuttuvan hinnan uudelleenyritys tarkistettiin testitiedoilla. Testipaketit poistettiin Pixelistä ajon jälkeen ja näytön asetukset palautettiin. Puhelimen tavallisen KnitTools-asennuksen päivitysaika säilyi ennallaan.

## Myöhempi työ

Google Playn suljetun testiradan todellinen hinta ja julkaisutarjous tarkistetaan Playsta asennetulla versiolla. Kauppakuvien uusintakuvaukset, kuvauslaitteen esimerkkisisältö ja markkinointiaineisto ovat erillinen työ. Kuvauskohtaiset korjaukset löytyvät [alkuperäisestä kuvakatselmuksesta](<KnitTools Screenshot Review 2026-12-04 - Closed Testing Fix List.md>).

## Englanninkieliset käyttöliittymätekstit

Taulukossa ovat muutetut, lisätyt ja poistetut englannin resurssit. Kuvien laskurilukema käyttää nyt samaa resurssia kuin istuntohistorian yksittäinen lukema.

| Resurssiavain | Aiempi teksti | Uusi teksti |
| --- | --- | --- |
| `add_yarn_to_my_yarn` | Add Yarn | Add yarn |
| `all_photos_title` | Progress Photos | Progress photos |
| `all_projects` | All Projects | All projects |
| `attach_pattern` | Add Pattern | Add pattern |
| `backup_title` | Backup & Restore | Backup & restore |
| `category_basic` | Basic Stitches | Basic stitches |
| `category_child_youth` | Child & Youth (2–16) | Child & youth (2–16) |
| `chart_symbols_title` | Chart Symbols | Chart symbols |
| `counter_history_title` | Counter History | Counter history |
| `counter_progress_format` | Counter %1$+d | Counter change %1$+d |
| `counter_step_custom_title` | %1$s per Tap | %1$s per tap |
| `counter_step_repeats_title` | Repeats per Tap | Repeats per tap |
| `counter_step_rounds_title` | Rounds per Tap | Rounds per tap |
| `counter_step_rows_title` | Rows per Tap | Rows per tap |
| `extra_counters_title` | Extra Counters | Extra counters |
| `folder_all_projects_description` | All Projects. Virtual view of every project. | All projects. Virtual view of every project. |
| `insights_all_time` | All Time | All time |
| `insights_this_month` | This Month | This month |
| `insights_this_week` | This Week | This week |
| `measurement_title` | Measurements and Gauge | Measurements and gauge |
| `new_project` | New Project | New project |
| `new_project_details_title` | New Project | New project |
| `pattern_picker_add_new` | — | Add new |
| `pattern_viewer_title` | Pattern Viewer | Pattern viewer |
| `photo_count_label_format` | Count %d | — |
| `progress_photos` | Progress Photos | Progress photos |
| `project_content_add_document` | Add Document | Add document |
| `project_content_add_pattern` | Add Pattern | Add pattern |
| `project_yarn_edit_title` | Edit Project Yarn | Edit project yarn |
| `saved_pattern_detail_attach_to_project` | Attach to Project | Attach to project |
| `saved_patterns_title` | Saved Patterns | Saved patterns |
| `select_all` | Select All | Select all |
| `select_projects` | Select Projects | Select projects |
| `session_history_title` | Session History | Session history |
| `session_row_range` | Counter %1$d → %2$d | Counter reading %1$d → %2$d |
| `session_row_single` | Count %1$d | Counter reading %1$d |
| `show_completed` | Show Completed | Show completed |
| `size_charts_title` | Size Charts | Size charts |
| `sort_created_date` | Created Date | Created date |
| `sort_last_updated` | Last Updated | Last updated |
| `status_in_stash` | In Stash | In stash |
| `status_in_use` | In Use | In use |
| `sym_cable_2_2_left_name` | Cable 2/2 Left | Cable 2/2 left |
| `sym_cable_2_2_right_name` | Cable 2/2 Right | Cable 2/2 right |
| `sym_cable_3_3_left_name` | Cable 3/3 Left | Cable 3/3 left |
| `sym_cable_3_3_right_name` | Cable 3/3 Right | Cable 3/3 right |
| `sym_lifted_inc_left_name` | Lifted Inc Left | Lifted inc left |
| `sym_lifted_inc_right_name` | Lifted Inc Right | Lifted inc right |
| `sym_no_stitch_name` | No Stitch | No stitch |
| `sym_slip_purlwise_name` | Slip Purlwise | Slip purlwise |
| `sym_yarn_over_name` | Yarn Over | Yarn over |
| `tip_imperial_units_desc` | Sets inches and yards as the default calculator units. Gauge defaults to measurements per 4 inches instead of per 10 cm. You can change units in Measurements and Gauge. | Sets inches and yards as the default calculator units. Gauge defaults to measurements per 4 inches instead of per 10 cm. You can change units in Measurements and gauge. |
| `tool_cast_on_calculator` | Cast On Calculator | Cast on calculator |
| `tool_gauge_converter` | Measurements and Gauge | Measurements and gauge |
| `tool_increase_decrease` | Increase / Decrease | Increase / decrease |
| `tool_needle_sizes` | Needle Sizes | Needle sizes |
| `tool_yarn_estimator` | Yarn Estimator | Yarn estimator |
| `web_pattern_add` | Add Web Pattern | Add web pattern |
| `web_pattern_delete_confirm_message` | %1$s will be removed from Saved Patterns in the Library.<br><br>Any PDF annotations made in the Library for this pattern will also be deleted and will no longer appear in projects. PDFs already attached to projects and PDF annotations made within projects will be kept. | %1$s will be removed from Saved patterns in the Library.<br><br>Any PDF annotations made in the Library for this pattern will also be deleted and will no longer appear in projects. PDFs already attached to projects and PDF annotations made within projects will be kept. |
| `web_pattern_edit_title` | Edit Web Pattern | Edit web pattern |
| `web_pattern_review_changes` | Review Changes | Review changes |
| `widget_name` | Project Counter | Project counter |
| `work_session_discard_pending` | Discard pending and stop | Skip interval and stop |
| `work_session_pending_rows_format` | Pending counter progress: %1$d | Counter change since confirmation %1$+d |
| `work_session_skip_interval_explanation` | — | Skipping this interval saves only the confirmed time and progress. Your project counter keeps its current reading. |
| `completed_next_project` | Start Your Next Project | Start your next project |
| `completed_title_crochet` | Fastened Off! | Fastened off! |
| `completed_title_knitting` | Bound Off! | Bound off! |
| `guide_continue_count_title` | Count as You Go | Count as you go |
| `guide_continue_find_title` | Find It Again | Find it again |
| `guide_continue_project_page_title` | Project Page and Counter | Project page and counter |
| `guide_continue_step_title` | Count More Than One | Count more than one |
| `guide_continue_undo_title` | Undo Mistakes | Undo mistakes |
| `guide_continue_widget_title` | Count from Your Home Screen | Count from your home screen |
| `guide_details_counters_title` | Extra Counters | Extra counters |
| `guide_details_photos_title` | Progress Photos | Progress photos |
| `guide_details_reminders_title` | Row Reminders | Row reminders |
| `guide_entry_settings` | How to Use KnitTools | How to use KnitTools |
| `guide_pattern_attach_title` | Attach Your Pattern | Attach your pattern |
| `guide_pattern_camera_title` | Paper Patterns | Paper patterns |
| `guide_pattern_documents_title` | Several Documents | Several documents |
| `guide_pattern_markup_title` | Read and Mark Up | Read and mark up |
| `guide_pattern_reading_line_title` | The Reading Line | The reading line |
| `guide_screen_title` | How to Use KnitTools | How to use KnitTools |
| `guide_tools_work_time_title` | Work Time | Work time |
| `guide_topic_continue_title` | Continue a Project | Continue a project |
| `guide_topic_details_title` | Remember the Details | Remember the details |
| `guide_topic_pattern_title` | Follow Your Pattern | Follow your pattern |
| `guide_topic_tools_title` | Calculate, Track and Back Up | Calculate, track and back up |
| `guide_topic_yarn_title` | Keep Yarn Organized | Keep yarn organized |
| `guide_yarn_project_title` | Yarn for This Project | Yarn for this project |
| `guide_yarn_remaining_title` | What Remaining Means | What remaining means |
| `journey_continue_title` | Keep Making with KnitTools | Keep making with KnitTools |
| `journey_counter_crochet_title` | Tap + for Every Round | Tap + for every round |
| `journey_counter_title` | Tap + for Every Row | Tap + for every row |
| `journey_craft_title` | Do You Knit or Crochet? | Do you knit or crochet? |
| `journey_needs_title` | What Should KnitTools Keep Track Of? | What should KnitTools keep track of? |
| `journey_project_crochet_title` | What's on Your Hook? | What's on your hook? |
| `journey_project_title` | What's on Your Needles? | What's on your needles? |
| `journey_ready_title` | Your Project Is Ready | Your project is ready |
| `journey_toolbox_title` | And That's Just the Counter | And that's just the counter |
| `journey_trial_title` | Try Pro Free for 14 Days | Try Pro free for 14 days |
| `onboarding_pro_adds_title` | Pro Adds | Pro adds |
| `onboarding_pro_counters_title` | Count Repeats Next to Your Rows | Count repeats next to your rows |
| `onboarding_pro_free_title` | Free Forever | Free forever |
| `onboarding_pro_group_projects_title` | Projects and Materials | Projects and materials |
| `onboarding_pro_group_workflow_title` | Counting and Workflow | Counting and workflow |
| `onboarding_pro_intro` | More Projects, Deeper Tools | More projects, deeper tools |
| `onboarding_pro_notes_title` | Leave a Note for Next Time | Leave a note for next time |
| `onboarding_pro_pattern_pdf_title` | Turn a Paper Pattern into a PDF | Turn a paper pattern into a PDF |
| `onboarding_pro_photos_title` | Save Your Progress in Photos | Save your progress in photos |
| `onboarding_pro_projects_title` | Keep Every Project in Progress | Keep every project in progress |
| `onboarding_pro_reactivation_title` | Keep This Project in Progress | Keep this project in progress |
| `onboarding_pro_reminders_title` | Remember the Next Decrease | Remember the next decrease |
| `onboarding_pro_yarn_title` | Build Your Yarn Library | Build your yarn library |
| `pro_prompt_instruction_paste_title` | Fill the Calculator from Your Pattern | Fill the calculator from your pattern |
| `pro_prompt_widget_pin_title` | Count from Your Home Screen | Count from your home screen |
| `project_setup_title` | Make This Project Your Own | Make this project your own |
| `start_compact_title_crochet` | What's on Your Hook? | What's on your hook? |
| `start_compact_title_knitting` | What's on Your Needles? | What's on your needles? |
| `trial_ended_screen_title` | Your Pro Trial Has Ended | Your Pro trial has ended |
| `trial_journey_title` | Your Pro Trial | Your Pro trial |
| `trial_started_screen_title` | Your Pro Trial Has Started | Your Pro trial has started |
| `trial_three_days_left` | 3 days of your trial left. | 3 days of your trial left |
| `welcome_screen_title` | Pick Up Where You Left Off | Pick up where you left off |
