package com.dmg.sound;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.OpenableColumns;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pestaña "Archivos": mejora el sonido de un audio o video guardado y lo exporta
 * (decodifica, aplica la cadena de DMG Sound, y vuelve a codificar a AAC).
 */
final class FilesPage extends FrameLayout {

    private final MainActivity host;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final Button btnPick;
    private final Button btnProcess;
    private final Button btnCancel;
    private final Button btnPlay;
    private final Button btnShare;
    private final TextView txtFile;
    private final TextView txtStatus;
    private final TextView txtIntensity;
    private final SeekBar seekIntensity;
    private final RadioGroup radioPreset;
    private final ProgressBar progress;
    private final View rowResult;

    private Uri inputUri;
    private String inputBaseName = "audio";
    private Transcoder transcoder;
    private boolean working;

    private Uri resultUri;
    private boolean resultIsVideo;

    FilesPage(final MainActivity host) {
        super(host);
        this.host = host;
        LayoutInflater.from(host).inflate(R.layout.page_files, this, true);

        btnPick = findViewById(R.id.btnPick);
        btnProcess = findViewById(R.id.btnProcess);
        btnCancel = findViewById(R.id.btnCancel);
        btnPlay = findViewById(R.id.btnPlay);
        btnShare = findViewById(R.id.btnShare);
        txtFile = findViewById(R.id.txtFile);
        txtStatus = findViewById(R.id.txtStatus);
        txtIntensity = findViewById(R.id.txtIntensity);
        seekIntensity = findViewById(R.id.seekIntensity);
        radioPreset = findViewById(R.id.radioPreset);
        progress = findViewById(R.id.progress);
        rowResult = findViewById(R.id.rowResult);
        applyTheme();

        btnPick.setOnClickListener(v -> pickFile());
        btnProcess.setOnClickListener(v -> startProcessing());
        btnCancel.setOnClickListener(v -> {
            if (transcoder != null) transcoder.cancel();
            btnCancel.setEnabled(false);
            txtStatus.setText("Cancelando…");
        });
        btnPlay.setOnClickListener(v -> openResult(false));
        btnShare.setOnClickListener(v -> openResult(true));

        seekIntensity.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int value, boolean fromUser) {
                txtIntensity.setText("Intensidad: " + value + "%");
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
    }

    void release() {
        if (transcoder != null) transcoder.cancel();
        executor.shutdownNow();
    }

    // ------------------------------------------------------------ selección de archivo

    private void pickFile() {
        if (working) return;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "video/*"});
        host.startActivityForResult(i, MainActivity.REQ_PICK);
    }

    /** Llamado por la actividad con el archivo elegido o compartido. */
    void setInput(Uri uri) {
        if (working) return;
        inputUri = uri;
        String name = queryName(uri);
        txtFile.setText(name);
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        inputBaseName = base.replaceAll("[\\\\/:*?\"<>|]", "_");
        if (inputBaseName.trim().isEmpty()) inputBaseName = "audio";
        btnProcess.setEnabled(true);
        rowResult.setVisibility(View.GONE);
        txtStatus.setText("");
    }

    private String queryName(Uri uri) {
        String name = null;
        try (Cursor c = host.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (c != null && c.moveToFirst()) name = c.getString(0);
        } catch (Exception ignored) {
        }
        if (name == null) name = uri.getLastPathSegment();
        return name != null ? name : "audio";
    }

    // ------------------------------------------------------------ procesamiento

    private int selectedPreset() {
        int id = radioPreset.getCheckedRadioButtonId();
        if (id == R.id.rbBass) return AudioDsp.PRESET_BASS;
        if (id == R.id.rbVoice) return AudioDsp.PRESET_VOICE;
        if (id == R.id.rbSoft) return AudioDsp.PRESET_SOFT;
        return AudioDsp.PRESET_BOOST;
    }

    private void startProcessing() {
        if (inputUri == null || working) return;

        if (Build.VERSION.SDK_INT < 29
                && host.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            host.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    MainActivity.REQ_WRITE);
            return;
        }

        final AudioDsp.Params params =
                AudioDsp.Params.forPreset(selectedPreset(), seekIntensity.getProgress() / 100f);
        final Uri source = inputUri;
        final String base = inputBaseName;
        final Transcoder job = new Transcoder(host.getApplicationContext());
        transcoder = job;

        setWorking(true);
        progress.setIndeterminate(true);
        txtStatus.setText("Procesando… no cierres la app");

        executor.execute(() -> {
            File tmp = new File(host.getCacheDir(), "dmg_work.tmp");
            try {
                Transcoder.Result r = job.run(source, tmp, params, pct -> host.runOnUiThread(() -> {
                    progress.setIndeterminate(false);
                    progress.setProgress(pct);
                    txtStatus.setText("Procesando… " + pct + "%");
                }));
                final Uri saved = MediaSaver.save(host.getApplicationContext(), tmp, base, r.hasVideo);
                final boolean video = r.hasVideo;
                final boolean dropped = r.videoDropped;
                host.runOnUiThread(() -> {
                    resultUri = saved;
                    resultIsVideo = video;
                    String msg = "Listo ✓ Guardado en " + MediaSaver.folderLabel(video);
                    if (dropped) {
                        msg += "\n(El video original usa un formato que MP4 no admite: se guardó solo el audio.)";
                    }
                    txtStatus.setText(msg);
                    rowResult.setVisibility(View.VISIBLE);
                    setWorking(false);
                });
            } catch (Transcoder.CancelledException e) {
                host.runOnUiThread(() -> {
                    txtStatus.setText("Cancelado.");
                    setWorking(false);
                });
            } catch (Exception e) {
                final String m = e.getMessage() != null ? e.getMessage() : e.toString();
                host.runOnUiThread(() -> {
                    txtStatus.setText("No se pudo procesar: " + m);
                    setWorking(false);
                });
            } finally {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        });
    }

    private void setWorking(boolean on) {
        working = on;
        btnPick.setEnabled(!on);
        btnProcess.setEnabled(!on && inputUri != null);
        btnCancel.setEnabled(true);
        btnCancel.setVisibility(on ? View.VISIBLE : View.GONE);
        progress.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) {
            rowResult.setVisibility(View.GONE);
            host.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            host.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    void onWritePermissionResult(boolean granted) {
        if (granted) {
            startProcessing();
        } else {
            Toast.makeText(host, "Se necesita permiso de almacenamiento para guardar el resultado.",
                    Toast.LENGTH_LONG).show();
        }
    }

    // ------------------------------------------------------------ resultado

    private void openResult(boolean share) {
        if (resultUri == null) return;
        String mime = MediaSaver.mimeFor(resultIsVideo);
        try {
            if (share) {
                Intent s = new Intent(Intent.ACTION_SEND);
                s.setType(mime);
                s.putExtra(Intent.EXTRA_STREAM, resultUri);
                s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                host.startActivity(Intent.createChooser(s, "Compartir"));
            } else {
                Intent v = new Intent(Intent.ACTION_VIEW);
                v.setDataAndType(resultUri, mime);
                v.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                host.startActivity(v);
            }
        } catch (ActivityNotFoundException e) {
            Toast.makeText(host, "No hay ninguna app para abrir este archivo.", Toast.LENGTH_SHORT).show();
        }
    }

    /** Pinta los controles de este XML con el color y el cristal del tema. */
    private void applyTheme() {
        int accent = Theme.accent();
        int onAccent = Segmented.isLight(accent) ? 0xFF101018 : Ui.WHITE;
        android.content.res.ColorStateList tint = android.content.res.ColorStateList.valueOf(accent);
        btnPick.setBackground(Ui.secondaryButton());
        btnPick.setTextColor(Ui.WHITE);
        btnShare.setBackground(Ui.secondaryButton());
        btnShare.setTextColor(Ui.WHITE);
        btnCancel.setBackground(Ui.secondaryButton());
        btnProcess.setBackground(Ui.primaryButton());
        btnProcess.setTextColor(onAccent);
        btnPlay.setBackground(Ui.primaryButton());
        btnPlay.setTextColor(onAccent);
        seekIntensity.setProgressTintList(tint);
        seekIntensity.setThumbTintList(tint);
        progress.setProgressTintList(tint);
        for (int i = 0; i < radioPreset.getChildCount(); i++) {
            View c = radioPreset.getChildAt(i);
            if (c instanceof android.widget.RadioButton) {
                ((android.widget.RadioButton) c).setButtonTintList(tint);
            }
        }
    }
}
