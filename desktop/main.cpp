#include <QApplication>
#include <QMainWindow>
#include <QWidget>
#include <QVBoxLayout>
#include <QHBoxLayout>
#include <QPushButton>
#include <QSlider>
#include <QLabel>
#include <QComboBox>
#include <QFileDialog>
#include <QInputDialog>
#include <QMessageBox>
#include <QDesktopServices>
#include <QUrl>
#include <QTimer>
#include <QMouseEvent>
#include <QLineEdit>
#include <QStringList>
#include <vlc/vlc.h>

class PlyraWindow final : public QMainWindow {
    Q_OBJECT
public:
    PlyraWindow() {
        setWindowTitle("Plyra Player");
        resize(1080, 680);
        setStyleSheet("QMainWindow,QWidget{background:#080b12;color:#f2f6fc;font-family:'Segoe UI',sans-serif}"
                      "QPushButton,QComboBox{background:#172233;border:1px solid #30435a;border-radius:9px;padding:8px 12px}"
                      "QPushButton:hover{border-color:#39d9ff} QSlider::groove:horizontal{height:5px;background:#273244}"
                      "QSlider::handle:horizontal{background:#39d9ff;width:13px;margin:-5px 0;border-radius:6px}");
        auto *root = new QWidget(this);
        auto *layout = new QVBoxLayout(root);
        auto *top = new QHBoxLayout;
        auto *brand = new QLabel("<span style='color:#39d9ff'>▶</span> <b style='font-size:20px'>Plyra Player</b><br><span style='color:#91a0b5'>Every Frame. Every Format.</span>");
        top->addWidget(brand); top->addStretch();
        auto *open = new QPushButton("Open media");
        auto *url = new QPushButton("Open URL");
        auto *web = new QPushButton("Web search ↗");
        top->addWidget(open); top->addWidget(url); top->addWidget(web);
        layout->addLayout(top);
        video_ = new QWidget(root);
        video_->setMinimumHeight(280);
        video_->setStyleSheet("background:#000;border:1px solid #263245;border-radius:12px");
        layout->addWidget(video_, 1);
        title_ = new QLabel("Nothing playing");
        layout->addWidget(title_);
        seek_ = new QSlider(Qt::Horizontal);
        seek_->setRange(0, 1000);
        layout->addWidget(seek_);
        auto *controls = new QHBoxLayout;
        auto *back = new QPushButton("−10s");
        play_ = new QPushButton("▶ / Ⅱ");
        auto *forward = new QPushButton("+10s");
        auto *audio = new QPushButton("Audio track");
        auto *addAudio = new QPushButton("Add audio");
        auto *subs = new QPushButton("Subtitle track");
        auto *addSubs = new QPushButton("Load subtitle");
        speed_ = new QComboBox;
        speed_->addItems({"0.5×","0.75×","1×","1.25×","1.5×","1.75×","2×"});
        speed_->setCurrentIndex(2);
        controls->addWidget(back); controls->addWidget(play_); controls->addWidget(forward);
        controls->addWidget(audio); controls->addWidget(addAudio); controls->addWidget(subs); controls->addWidget(addSubs);
        controls->addWidget(speed_);
        layout->addLayout(controls);
        setCentralWidget(root);

        const char *args[] = {"--no-video-title-show", "--network-caching=1000"};
        vlc_ = libvlc_new(2, args);
        if (!vlc_) {
            QMessageBox::critical(this, "Plyra", "Could not initialize libVLC. Install VLC/libVLC and try again.");
            return;
        }
        player_ = libvlc_media_player_new(vlc_);
#if defined(Q_OS_WIN)
        libvlc_media_player_set_hwnd(player_, reinterpret_cast<void*>(video_->winId()));
#elif defined(Q_OS_MACOS)
        libvlc_media_player_set_nsobject(player_, reinterpret_cast<void*>(video_->winId()));
#else
        libvlc_media_player_set_xwindow(player_, static_cast<uint32_t>(video_->winId()));
#endif
        connect(open, &QPushButton::clicked, this, [this] { openFile(); });
        connect(url, &QPushButton::clicked, this, [this] { openUrl(); });
        connect(web, &QPushButton::clicked, this, [] { QDesktopServices::openUrl(QUrl("https://www.google.com")); });
        connect(play_, &QPushButton::clicked, this, [this] {
            if (!player_) return;
            if (libvlc_media_player_is_playing(player_)) libvlc_media_player_set_pause(player_, 1);
            else libvlc_media_player_play(player_);
        });
        connect(back, &QPushButton::clicked, this, [this] { if(player_) libvlc_media_player_set_time(player_, qMax<qint64>(0,libvlc_media_player_get_time(player_)-10000)); });
        connect(forward, &QPushButton::clicked, this, [this] { if(player_) libvlc_media_player_set_time(player_, libvlc_media_player_get_time(player_)+10000); });
        connect(seek_, &QSlider::sliderMoved, this, [this](int p) { if(player_ && libvlc_media_player_get_length(player_)>0) libvlc_media_player_set_position(player_, p/1000.0f); });
        connect(speed_, &QComboBox::currentIndexChanged, this, [this](int i) { if(player_) libvlc_media_player_set_rate(player_, rates_[i]); });
        connect(audio, &QPushButton::clicked, this, [this] { chooseTrack(false); });
        connect(subs, &QPushButton::clicked, this, [this] { chooseTrack(true); });
        connect(addSubs, &QPushButton::clicked, this, [this] { addSlave(true); });
        connect(addAudio, &QPushButton::clicked, this, [this] { addSlave(false); });
        timer_ = new QTimer(this);
        connect(timer_, &QTimer::timeout, this, [this] {
            if (!player_ || seek_->isSliderDown()) return;
            const auto length = libvlc_media_player_get_length(player_);
            const auto time = libvlc_media_player_get_time(player_);
            if (length > 0) seek_->setValue(static_cast<int>(time * 1000 / length));
        });
        timer_->start(400);
    }

    ~PlyraWindow() override {
        if (player_) { libvlc_media_player_stop(player_); libvlc_media_player_release(player_); }
        if (vlc_) libvlc_release(vlc_);
    }
private:
    void playMedia(const QString &mrl, const QString &display) {
        if (!player_ || mrl.isEmpty()) return;
        auto *media = libvlc_media_new_location(vlc_, mrl.toUtf8().constData());
        if (!media) media = libvlc_media_new_path(vlc_, mrl.toUtf8().constData());
        if (!media) { QMessageBox::warning(this, "Plyra", "Could not open this media source."); return; }
        libvlc_media_player_set_media(player_, media);
        libvlc_media_release(media);
        title_->setText(display);
        libvlc_media_player_play(player_);
    }
    void openFile() {
        const auto path = QFileDialog::getOpenFileName(this, "Open media", QString(), "Media files (*.mkv *.mp4 *.mov *.avi *.webm *.m4v *.ts *.mpg *.mpeg *.mp3 *.flac *.wav *.m4a *.aac *.ogg);;All files (*)");
        if (!path.isEmpty()) playMedia(path, path);
    }
    void openUrl() {
        bool ok = false;
        const auto value = QInputDialog::getText(this, "Open network media", "HTTP(S), RTSP, FTP or SMB URL:", QLineEdit::Normal, QString(), &ok);
        if (ok && !value.trimmed().isEmpty()) playMedia(value.trimmed(), value.trimmed());
    }
    void addSlave(bool subtitle) {
        if (!player_) return;
        const auto path = QFileDialog::getOpenFileName(this, subtitle ? "Load subtitle" : "Add external audio", QString(),
            subtitle ? "Subtitles (*.srt *.ass *.ssa *.vtt *.sub);;All files (*)" : "Audio (*.aac *.ac3 *.m4a *.mp3 *.flac *.wav *.ogg);;All files (*)");
        if (path.isEmpty()) return;
        const auto uri = QUrl::fromLocalFile(path).toString(QUrl::FullyEncoded);
        const int type = subtitle ? libvlc_media_slave_type_subtitle : libvlc_media_slave_type_audio;
        if (libvlc_media_player_add_slave(player_, static_cast<libvlc_media_slave_type_t>(type), uri.toUtf8().constData(), true) != 0)
            QMessageBox::warning(this, "Plyra", "The external track could not be attached to the current media.");
    }
    void chooseTrack(bool subtitle) {
        if (!player_) return;
        libvlc_track_description_t *tracks = subtitle ? libvlc_video_get_spu_description(player_) : libvlc_audio_get_track_description(player_);
        QStringList labels;
        QList<int> ids;
        for (auto *t = tracks; t; t = t->p_next) { labels << QString::fromUtf8(t->psz_name ? t->psz_name : "Track"); ids << t->i_id; }
        if (tracks) libvlc_track_description_list_release(tracks);
        if (labels.isEmpty()) { QMessageBox::information(this, "Plyra", "No tracks are available for this media."); return; }
        bool ok = false;
        const auto choice = QInputDialog::getItem(this, subtitle ? "Subtitle track" : "Audio track", "Select track:", labels, 0, false, &ok);
        if (!ok) return;
        const int id = ids[labels.indexOf(choice)];
        if (subtitle) libvlc_video_set_spu(player_, id); else libvlc_audio_set_track(player_, id);
    }
    libvlc_instance_t *vlc_ = nullptr;
    libvlc_media_player_t *player_ = nullptr;
    QWidget *video_ = nullptr;
    QLabel *title_ = nullptr;
    QPushButton *play_ = nullptr;
    QSlider *seek_ = nullptr;
    QComboBox *speed_ = nullptr;
    QTimer *timer_ = nullptr;
    const float rates_[7] = {0.5f,0.75f,1.0f,1.25f,1.5f,1.75f,2.0f};
};

#include "main.moc"
int main(int argc, char **argv) {
    QApplication app(argc, argv);
    PlyraWindow window;
    window.show();
    return app.exec();
}
