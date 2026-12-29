package io.github.eugeniusz_gienek.swarmui;

import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import io.github.eugeniusz_gienek.swarmui.net.Trouble;
import io.github.eugeniusz_gienek.swarmui.swarm.Api;
import io.github.eugeniusz_gienek.swarmui.swarm.Changes;
import io.github.eugeniusz_gienek.swarmui.swarm.Fields;
import io.github.eugeniusz_gienek.swarmui.swarm.Json;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/** The server's models, LoRAs and so on. Either to look around, or to choose one for something. */
final class ModelsPage extends Page {
    static final String WILDCARDS = Changes.WILDCARDS;
    /** While somebody looks at the models, the server looks for new ones at most this often. */
    private static final long OFTEN = 30_000;
    /** The usual order. Whatever else the server has comes behind these. */
    private static final List<String> ORDER = Arrays.asList("Stable-Diffusion", "LoRA", "Embedding", "VAE", "ControlNet", "Clip", "ClipVision");

    private final Consumer<String> choose;
    private final boolean picking;
    private String type;
    private LinearLayout header, chips, folderChips, notes;
    private View folderStrip;
    private ListView list;
    private Rows<JSONObject> rows;
    private EditText search;
    private final List<JSONObject> all = new ArrayList<>(), found = new ArrayList<>();
    private List<String> inside = new ArrayList<>();
    private String folder = "", wanted = "", sort = "Name";
    private boolean searching, loading, fitting = true;
    private Api loaded;
    private Trouble trouble;
    private int turn, seen;
    private Download download;

    /** With a type and choose it's for picking one of them. */
    ModelsPage(MainActivity activity, String type, Consumer<String> choose) {
        super(activity);
        this.choose = choose;
        picking = choose != null;
        this.type = type == null ? ORDER.get(0) : type;
    }

    @Override
    View make() {
        LinearLayout page = Ui.column(activity);
        header = Ui.column(activity);
        page.addView(header);
        chips = Ui.row(activity);
        chips.setPadding(dp(12), dp(2), dp(12), dp(8));
        if (!picking) page.addView(Ui.strip(activity, chips));
        folderChips = Ui.row(activity);
        folderChips.setPadding(dp(12), 0, dp(12), dp(8));
        folderStrip = Ui.strip(activity, folderChips);
        page.addView(folderStrip);
        notes = Ui.column(activity);
        notes.setPadding(dp(16), 0, dp(16), 0);
        page.addView(notes);
        list = new ListView(activity);
        list.setDivider(null);
        list.setSelector(new ColorDrawable(0));
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, dp(12));
        rows = new Rows<>(found, this::row);
        list.setAdapter(rows);
        page.addView(list, new LinearLayout.LayoutParams(Ui.FULL, 0, 1));
        fillHeader();
        fillTypes();
        return page;
    }

    private void fillHeader() {
        header.removeAllViews();
        List<View> actions = new ArrayList<>();
        actions.add(Ui.iconButton(activity, searching ? R.drawable.ic_close : R.drawable.ic_search, searching ? R.string.close_search : R.string.search, () -> {
            searching = !searching;
            if (!searching) wanted = "";
            fillHeader();
            filter();
            if (searching) Ui.keyboard(search, true);
        }));
        actions.add(Ui.iconButton(activity, R.drawable.ic_sort, R.string.sort, () -> Sheet.choose(activity, text(R.string.sort), Arrays.asList("Name", "Title", "DateCreated", "DateModified"),
                way -> text(way.equals("Name") ? R.string.sort_name : way.equals("Title") ? R.string.sort_title : way.equals("DateCreated") ? R.string.sort_created : R.string.sort_modified), null, sort, way -> {
                    sort = way;
                    load();
                })));
        actions.add(Ui.iconButton(activity, R.drawable.ic_more, R.string.more_actions, this::menu));
        header.addView(top(text(picking ? (type.equals("LoRA") ? R.string.choose_lora : R.string.choose_model) : R.string.tab_models), picking, actions.toArray(new View[0])));
        if (searching) {
            search = Ui.input(activity, text(R.string.search_models), wanted, Ui.NAME);
            search.setBackground(Ui.shape(activity, R.color.card, 14));
            Ui.typed(search, text -> {
                wanted = text.trim().toLowerCase(Locale.ROOT);
                filter();
            });
            LinearLayout.LayoutParams params = Ui.wide();
            params.setMargins(dp(12), 0, dp(12), dp(8));
            header.addView(search, params);
        }
    }

    private void menu() {
        Sheet sheet = new Sheet(activity);
        sheet.item(R.drawable.ic_refresh, text(R.string.refresh_lists), text(R.string.refresh_lists_words), () -> {
            lookFor(activity);
        });
        if (swarm.may("download_models") && !type.equals(WILDCARDS)) sheet.item(R.drawable.ic_save, text(R.string.download_model), text(R.string.download_model_words), this::askDownload);
        if (type.equals(WILDCARDS) && swarm.may("edit_wildcards")) sheet.item(R.drawable.ic_add, R.string.new_wildcard, () -> Sheet.type(activity, text(R.string.new_wildcard), text(R.string.name), "", Ui.NAME, text(R.string.next), name -> {
            if (!name.isEmpty()) activity.open(new WildcardPage(activity, name, ""));
        }));
        sheet.show();
    }

    /** Somebody wants the server to look for new models right now, so there's an answer in any case. */
    static void lookFor(MainActivity activity) {
        Swarm swarm = Swarm.get(activity);
        Ui.say(activity, R.string.refreshing);
        swarm.refresh(true, changes -> {
            if (changes == null || say(activity, changes)) return;
            if (swarm.may("control_model_refresh")) Ui.say(activity, R.string.nothing_new);
            else new Sheet(activity).title(activity.getText(R.string.nothing_new)).words(activity.getText(R.string.no_refresh_right)).show();
        });
    }

    /** One is called by its name, more are counted. */
    private static boolean say(MainActivity activity, Changes changes) {
        List<String> says = new ArrayList<>(), added = Changes.names(changes.added), gone = Changes.names(changes.gone);
        if (!added.isEmpty()) says.add(activity.getString(R.string.new_ones, added.size() == 1 ? Fields.last(added.get(0)) : String.valueOf(added.size())));
        if (!gone.isEmpty()) says.add(activity.getString(R.string.gone_ones, gone.size() == 1 ? Fields.last(gone.get(0)) : String.valueOf(gone.size())));
        if (!says.isEmpty()) Ui.say(activity, String.join(" · ", says));
        return !says.isEmpty();
    }

    private String nameOf(String type) {
        switch (type) {
            case "Stable-Diffusion": return text(R.string.type_models);
            case "LoRA": return "LoRA";
            case "Embedding": return text(R.string.type_embeddings);
            case WILDCARDS: return text(R.string.type_wildcards);
            default: return type;
        }
    }

    private void fillTypes() {
        chips.removeAllViews();
        if (swarm.fields == null) return;
        List<String> types = new ArrayList<>();
        for (String one : ORDER) if (swarm.fields.models.containsKey(one)) types.add(one);
        List<String> others = new ArrayList<>(swarm.fields.models.keySet());
        others.removeAll(types);
        Collections.sort(others);
        types.addAll(others);
        types.add(WILDCARDS);
        for (String one : types) {
            Ui.addChip(chips, Ui.chip(activity, nameOf(one), one.equals(type), () -> {
                type = one;
                folder = "";
                fillTypes();
                load();
            }));
        }
    }

    private void fillFolders() {
        folderChips.removeAllViews();
        Fields.Kind model = type.equals("LoRA") && swarm.fields != null ? swarm.fields.kindOf("Stable-Diffusion", swarm.choice.get(swarm.fields, "model")) : null;
        if (model != null && model.compat != null) {
            Ui.addChip(folderChips, Ui.chip(activity, text(R.string.fits, model.compat.code.isEmpty() ? model.name : model.compat.code), fitting, () -> {
                fitting = !fitting;
                fillFolders();
                filter();
            }));
        }
        List<String> direct = new ArrayList<>();
        for (String one : inside) if (!one.contains("/")) direct.add(one);
        if (!folder.isEmpty()) {
            Ui.addChip(folderChips, Ui.chip(activity, text(R.string.all), false, () -> go("")));
            Ui.addChip(folderChips, Ui.chip(activity, folder, true, () -> go(folder.contains("/") ? folder.substring(0, folder.lastIndexOf('/')) : "")));
        }
        direct.sort(String.CASE_INSENSITIVE_ORDER);
        for (String one : direct) Ui.addChip(folderChips, Ui.withIcon(Ui.chip(activity, one, false, () -> go(folder.isEmpty() ? one : folder + "/" + one)), R.drawable.ic_folder, R.color.quiet));
        Ui.show(folderStrip, folderChips.getChildCount() > 0);
    }

    private void go(String to) {
        folder = to;
        load();
    }

    private void load() {
        load(false);
    }

    /** Quietly means that the old list stays until the new one is there, at the place where it is. */
    private void load(boolean quietly) {
        Api api = swarm.api;
        loaded = api;
        seen = swarm.lists;
        if (api == null) {
            fillNotes();
            return;
        }
        loading = true;
        trouble = null;
        int mine = ++turn;
        if (!quietly) {
            all.clear();
            filter();
        }
        String folder = this.folder, type = this.type;
        Work.run(() -> {
            JSONObject o = api.call("ListModels", "path", folder, "depth", 20, "subtype", type, "sortBy", sort);
            if (type.equals("Stable-Diffusion")) {
                Set<String> there = api.loaded();
                for (JSONObject one : Json.objects(o.optJSONArray("files"))) if (there.contains(Fields.clean(Json.text(one, "name", "")))) Json.put(one, "loaded", true);
            }
            return o;
        }, o -> {
            if (mine != turn) return;
            loading = false;
            inside = Json.texts(o, "folders");
            all.clear();
            all.addAll(Json.objects(o.optJSONArray("files")));
            if (quietly && !folder.isEmpty() && all.isEmpty() && inside.isEmpty()) {
                // The whole folder is gone
                go("");
                return;
            }
            fillFolders();
            filter();
            look();
        }, e -> {
            if (mine != turn) return;
            loading = false;
            trouble = e;
            fillNotes();
        });
    }

    /** What's new tells the page itself through {@link #news}. */
    private void look() {
        swarm.look(OFTEN, changes -> {
            if (changes != null && activity.current() == this) say(activity, changes);
        });
    }

    private void filter() {
        found.clear();
        Set<String> stars = swarm.starred.get(type);
        Fields.Kind model = swarm.fields == null ? null : swarm.fields.kindOf("Stable-Diffusion", swarm.choice.get(swarm.fields, "model"));
        String compat = fitting && type.equals("LoRA") && model != null && model.compat != null ? model.compat.id : null;
        List<JSONObject> rest = new ArrayList<>();
        for (JSONObject one : all) {
            String name = Json.text(one, "name", "");
            // What the server doesn't recognize could fit, so it stays
            if (compat != null && !one.isNull("compat_class") && !compat.equals(Json.text(one, "compat_class"))) continue;
            if (!wanted.isEmpty()) {
                String words = (name + " " + Json.text(one, "title", "") + " " + Json.text(one, "tags", "") + " " + Json.text(one, "trigger_phrase", "") + " " + Json.text(one, "class", "")).toLowerCase(Locale.ROOT);
                if (!words.contains(wanted)) continue;
            }
            if (stars != null && stars.contains(name)) found.add(one);
            else rest.add(one);
        }
        found.addAll(rest);
        rows.notifyDataSetChanged();
        fillNotes();
    }

    private void fillNotes() {
        notes.removeAllViews();
        if (download != null) notes.addView(download.view(), Ui.below(activity, 4));
        if (trouble != null) {
            notes.addView(TroubleWords.helpful(activity, trouble, this::load), Ui.below(activity, 4));
        } else if (swarm.api == null) {
            if (swarm.trouble != null) notes.addView(TroubleWords.helpful(activity, swarm.trouble, () -> swarm.connect(swarm.server)), Ui.below(activity, 4));
            else notes.addView(Ui.quiet(activity, text(R.string.connecting)), Ui.below(activity, 8));
        } else if (loading && all.isEmpty()) {
            notes.addView(Ui.quiet(activity, text(R.string.loading)), Ui.below(activity, 8));
        } else if (found.isEmpty()) {
            boolean hidden = !all.isEmpty() && wanted.isEmpty();
            notes.addView(Ui.quiet(activity, text(hidden ? R.string.none_fit : wanted.isEmpty() ? R.string.no_models_here : R.string.nothing_found)), Ui.below(activity, 8));
            if (hidden) {
                notes.addView(Ui.button(activity, text(R.string.show_all), false, () -> {
                    fitting = false;
                    fillFolders();
                    filter();
                }), Ui.below(activity, 8));
            } else if (wanted.isEmpty() || all.isEmpty()) {
                notes.addView(Ui.button(activity, text(R.string.refresh_lists), false, () -> lookFor(activity)), Ui.below(activity, 8));
            }
        }
    }

    @Override
    void shown() {
        if (loaded != swarm.api || trouble != null) {
            fillTypes();
            folder = "";
            load();
        } else if (seen != swarm.lists) {
            load(true);
        } else {
            filter();
            look();
        }
    }

    @Override
    public void news(int what) {
        if ((what & (Swarm.STATE | Swarm.FIELDS)) != 0) {
            fillTypes();
            if (loaded != swarm.api) load();
            else if (seen != swarm.lists) load(true);
        }
        if ((what & Swarm.USER) != 0) filter();
    }

    @Override
    boolean back() {
        if (folder.isEmpty()) return false;
        go(folder.contains("/") ? folder.substring(0, folder.lastIndexOf('/')) : "");
        return true;
    }

    private View row(JSONObject one, View old) {
        String name = Json.text(one, "name", ""), title = Json.text(one, "title", "");
        LinearLayout row = Ui.row(activity);
        row.setPadding(dp(16), dp(6), dp(4), dp(6));
        row.setBackground(Ui.tappable(activity, 0, 0));
        ImageView picture = new ImageView(activity);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        picture.setBackground(Ui.shape(activity, R.color.card, 12));
        Ui.rounded(picture, 12);
        String source = Json.text(one, type.equals(WILDCARDS) ? "image" : "preview_image", "");
        // The placeholder says nothing that an empty box doesn't say
        if (swarm.api != null && !source.isEmpty() && !source.contains("placeholder")) Pictures.get(activity).show(picture, swarm.api, Pictures.address(swarm.api, source), dp(72), null);
        row.addView(picture, Ui.square(activity, 60));
        LinearLayout words = Ui.column(activity);
        TextView first = Ui.oneLine(Ui.bold(activity, Fields.last(name), 15.5f));
        words.addView(first);
        String about = type.equals(WILDCARDS) ? Json.text(one, "raw", "").replace("\n", " · ") : Json.text(one, "class", "");
        int slash = name.lastIndexOf('/');
        if (slash > 0) about += (about.isEmpty() ? "" : " · ") + name.substring(0, slash);
        if (!about.isEmpty()) words.addView(Ui.oneLine(Ui.quiet(activity, about)));
        if (!title.isEmpty() && !title.equals(name) && !Fields.last(name).equals(title)) words.addView(Ui.oneLine(Ui.quiet(activity, title)));
        LinearLayout.LayoutParams params = Ui.rest();
        params.setMargins(dp(12), 0, dp(8), 0);
        row.addView(words, params);
        if (swarm.fresh.contains(type + "/" + Fields.clean(name))) row.addView(Ui.text(activity, text(R.string.is_new), 12, R.color.accent_ink));
        if (one.optBoolean("loaded")) {
            TextView loadedSign = Ui.text(activity, text(R.string.loaded), 12, R.color.good);
            row.addView(loadedSign);
        }
        if (!type.equals(WILDCARDS)) {
            Set<String> stars = swarm.starred.get(type);
            boolean on = stars != null && stars.contains(name);
            ImageView star = Ui.iconButton(activity, on ? R.drawable.ic_star_on : R.drawable.ic_star, on ? R.string.unstar : R.string.star, () -> swarm.star(type, name));
            star.setImageTintList(android.content.res.ColorStateList.valueOf(activity.getColor(on ? R.color.accent : R.color.faint)));
            row.addView(star);
        }
        if (picking) row.addView(Ui.iconButton(activity, R.drawable.ic_info, R.string.details, () -> activity.open(new ModelPage(activity, type, name))));
        row.setOnClickListener(v -> {
            if (picking) choose.accept(name);
            else if (type.equals(WILDCARDS)) activity.open(new WildcardPage(activity, name, null));
            else activity.open(new ModelPage(activity, type, name));
        });
        return row;
    }

    // ---- Downloading, which the server does ----

    private void askDownload() {
        EditText address = Ui.input(activity, "https://…", "", Ui.ADDRESS), name = Ui.input(activity, text(R.string.file_name), "", Ui.NAME);
        Ui.typed(address, text -> {
            // The name is mostly in the address already
            String last = text.replaceAll("[?#].*$", "").replaceAll("^.*/", "");
            if (last.matches("(?i).+\\.(safetensors|sft|gguf)")) name.setText(last.replaceAll("(?i)\\.(safetensors|sft|gguf)$", ""));
        });
        new Sheet(activity).title(text(R.string.download_to, nameOf(type))).words(text(R.string.download_words)).view(address).view(name).buttons(text(R.string.cancel), text(R.string.download), () -> {
            String from = address.getText().toString().trim(), as = name.getText().toString().trim();
            if (from.isEmpty() || as.isEmpty() || swarm.api == null) {
                Ui.say(activity, R.string.download_incomplete);
                return;
            }
            download = new Download(swarm.api, from, type, folder.isEmpty() ? as : folder + "/" + as);
            fillNotes();
        }).show();
        Ui.keyboard(address, true);
    }

    private final class Download {
        private final LinearLayout card = Ui.card(activity);
        private final TextView words = Ui.quiet(activity, "");
        private final android.widget.ProgressBar bar = new android.widget.ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        private volatile Api.Line line;

        Download(Api api, String from, String type, String name) {
            card.addView(Ui.oneLine(Ui.bold(activity, Fields.last(name), 15.5f)));
            bar.setMax(1000);
            bar.setIndeterminate(true);
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(activity.getColor(R.color.accent)));
            card.addView(bar, Ui.below(activity, 6));
            words.setText(R.string.starting);
            card.addView(words, Ui.below(activity, 2));
            card.addView(Ui.button(activity, text(R.string.cancel), false, () -> {
                Api.Line now = line;
                if (now != null) Work.quietly(() -> {
                    try {
                        now.send(Json.of("signal", "cancel"));
                    } catch (Trouble e) {
                        now.close();
                    }
                });
            }), Ui.below(activity, 8));
            Work.run(() -> {
                try (Api.Line now = api.line("DoModelDownloadWS", Json.of("url", from, "type", type, "name", name))) {
                    line = now;
                    for (JSONObject o; (o = now.next()) != null; ) {
                        if (o.has("error")) throw new Trouble(Trouble.Kind.SWARM, Json.text(o, "error"));
                        if (o.has("success")) return true;
                        double part = Json.number(o, "current_percent", 0), speed = Json.number(o, "per_second", 0);
                        Work.MAIN.post(() -> {
                            bar.setIndeterminate(false);
                            bar.setProgress((int) (part * 1000));
                            words.setText(text(R.string.download_state, (int) (part * 100), Ui.size(activity, speed)));
                        });
                    }
                }
                return false;
            }, good -> {
                download = null;
                Ui.say(activity, good ? R.string.download_done : R.string.t_broken);
                fillNotes();
                swarm.refresh(true, changes -> { });
            }, e -> {
                download = null;
                fillNotes();
                new Sheet(activity).title(text(R.string.download_failed)).words(e.kind == Trouble.Kind.SWARM ? e.getMessage() : TroubleWords.title(activity, e) + "\n" + TroubleWords.advice(activity, e)).show();
            });
        }

        View view() {
            if (card.getParent() != null) ((android.view.ViewGroup) card.getParent()).removeView(card);
            return card;
        }
    }
}
