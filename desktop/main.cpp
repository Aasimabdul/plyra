#include <QtWidgets>
#include <clocale>
#include <vlc/vlc.h>

namespace {
const QStringList kMediaExtensions = {"mkv","mp4","mov","avi","webm","m4v","ts","mpg","mpeg","flv","wmv","3gp",
                                      "mp3","flac","wav","m4a","aac","ogg","opus"};

QString formatTime(qint64 ms) {
    const qint64 s = qMax<qint64>(0, ms) / 1000;
    const QString tail = QString("%1:%2").arg(s % 3600 / 60, 2, 10, QChar('0')).arg(s % 60, 2, 10, QChar('0'));
    return s >= 3600 ? QString::number(s / 3600) + ":" + tail : tail;
}

// A source is either a local file path or a URL such as https://, rtsp://, ftp:// or smb://.
bool isUrl(const QString &source) { return source.contains("://"); }

QString displayName(const QString &source) {
    if (!isUrl(source)) return QFileInfo(source).fileName();
    const QUrl url(source);
    return url.fileName().isEmpty() ? url.host() : url.fileName();
}

// Never write user:password into history.
QString historyKey(const QString &source) {
    return isUrl(source) ? QUrl(source).toString(QUrl::RemoveUserInfo) : source;
}

libvlc_media_t *createMedia(libvlc_instance_t *vlc, const QString &source) {
    if (isUrl(source)) return libvlc_media_new_location(vlc, source.toUtf8().constData());
    return libvlc_media_new_path(vlc, QDir::toNativeSeparators(source).toUtf8().constData());
}

class SeekSlider final : public QSlider {
public:
    explicit SeekSlider(QWidget *parent = nullptr) : QSlider(Qt::Horizontal, parent) { setRange(0, 1000); }
protected:
    void mousePressEvent(QMouseEvent *event) override {
        if (event->button() == Qt::LeftButton && width() > 0) {
            setValue(static_cast<int>(1000 * event->position().x() / width()));
            emit sliderMoved(value());
        }
        QSlider::mousePressEvent(event);
    }
};
}

class PlyraWindow final : public QMainWindow {
    Q_OBJECT
public:
    explicit PlyraWindow(const QStringList &vlcArgs) {
        setWindowTitle("Plyra");
        setWindowIcon(makeIcon());
        setMinimumSize(640, 420);
        // Never open larger than the screen (the margin leaves room for the title bar and borders).
        resize(QSize(1100, 700).boundedTo(screen()->availableGeometry().size() - QSize(40, 60)));
        setAcceptDrops(true);
        buildUi();

        QList<QByteArray> storage;
        for (const auto &a : vlcArgs) storage << a.toUtf8();
        std::vector<const char *> argv;
        for (const auto &a : storage) argv.push_back(a.constData());
        vlc_ = libvlc_new(static_cast<int>(argv.size()), argv.data());
        if (!vlc_) return;
        player_ = libvlc_media_player_new(vlc_);
        libvlc_video_set_mouse_input(player_, 0);
        libvlc_video_set_key_input(player_, 0);
#if defined(Q_OS_WIN)
        libvlc_media_player_set_hwnd(player_, reinterpret_cast<void *>(video_->winId()));
#elif defined(Q_OS_MACOS)
        libvlc_media_player_set_nsobject(player_, reinterpret_cast<void *>(video_->winId()));
#else
        libvlc_media_player_set_xwindow(player_, static_cast<uint32_t>(video_->winId()));
#endif
        auto *timer = new QTimer(this);
        connect(timer, &QTimer::timeout, this, [this] { refresh(); });
        timer->start(300);
        showHistory();
    }

    ~PlyraWindow() override {
        savePosition();
        if (player_) {
            libvlc_media_player_stop(player_);
            libvlc_media_player_release(player_);
        }
        if (vlc_) libvlc_release(vlc_);
    }

    bool ready() const { return player_ != nullptr; }
    libvlc_media_player_t *player() const { return player_; }

    void open(const QStringList &sources, int start = 0) {
        if (sources.isEmpty()) return;
        queue_ = sources;
        playIndex(qBound(0, start, static_cast<int>(sources.size()) - 1));
    }

    void attachExternal(const QString &path, libvlc_media_slave_type_t type) {
        if (!player_ || path.isEmpty() || current_.isEmpty()) return;
        const auto uri = QUrl::fromLocalFile(path).toString(QUrl::FullyEncoded);
        const int before = trackCount(type);
        if (libvlc_media_player_add_slave(player_, type, uri.toUtf8().constData(), true) != 0) {
            status("The file could not be attached to the current media.");
            return;
        }
        QTimer::singleShot(1500, this, [this, type, before] {
            status(trackCount(type) > before ? "External track loaded"
                                             : "No new track appeared. The file may be damaged or unsupported.");
        });
    }

    int trackCount(libvlc_media_slave_type_t type) const {
        return type == libvlc_media_slave_type_subtitle ? libvlc_video_get_spu_count(player_)
                                                        : libvlc_audio_get_track_count(player_);
    }

protected:
    void dragEnterEvent(QDragEnterEvent *event) override {
        if (event->mimeData()->hasUrls()) event->acceptProposedAction();
    }

    void dropEvent(QDropEvent *event) override {
        QStringList files;
        for (const auto &url : event->mimeData()->urls()) {
            if (!url.isLocalFile()) continue;
            const auto path = url.toLocalFile();
            const auto suffix = QFileInfo(path).suffix().toLower();
            if (QStringList{"srt","ass","ssa","vtt","sub"}.contains(suffix))
                attachExternal(path, libvlc_media_slave_type_subtitle);
            else
                files << path;
        }
        open(files);
    }

    void closeEvent(QCloseEvent *event) override {
        savePosition();
        QMainWindow::closeEvent(event);
    }

    bool eventFilter(QObject *watched, QEvent *event) override {
        if (watched == video_ && event->type() == QEvent::MouseButtonDblClick) {
            toggleFullscreen();
            return true;
        }
        return QMainWindow::eventFilter(watched, event);
    }

private:
    static QIcon makeIcon() {
        QPixmap pixmap(128, 128);
        pixmap.fill(Qt::transparent);
        QPainter painter(&pixmap);
        painter.setRenderHint(QPainter::Antialiasing);
        painter.setPen(Qt::NoPen);
        painter.setBrush(QColor("#080b12"));
        painter.drawRoundedRect(0, 0, 128, 128, 28, 28);
        painter.setBrush(QColor("#39d9ff"));
        painter.drawPolygon(QPolygon({{48, 34}, {100, 64}, {48, 94}}));
        painter.setBrush(QColor("#3983ff"));
        painter.drawRect(30, 34, 9, 60);
        return QIcon(pixmap);
    }

    QPushButton *button(QHBoxLayout *row, const QString &text, const QString &tip, std::function<void()> action) {
        auto *b = new QPushButton(text);
        b->setToolTip(tip);
        b->setAccessibleName(tip);
        b->setFocusPolicy(Qt::TabFocus);
        row->addWidget(b);
        connect(b, &QPushButton::clicked, this, [action] { action(); });
        return b;
    }

    void shortcut(const QKeySequence &key, std::function<void()> action) {
        auto *s = new QShortcut(key, this);
        s->setContext(Qt::ApplicationShortcut);
        connect(s, &QShortcut::activated, this, [action] { action(); });
    }

    void buildUi() {
        setStyleSheet(
            "QMainWindow,QWidget{background:#080b12;color:#f2f6fc}"
            "QPushButton,QComboBox,QLineEdit{background:#111927;border:1px solid #26354b;border-radius:8px;padding:6px 10px}"
            "QPushButton:hover,QPushButton:focus{border-color:#39d9ff}"
            "QListWidget{background:#0c111b;border:1px solid #26354b;border-radius:8px}"
            "QListWidget::item{padding:7px}QListWidget::item:selected{background:#182438;color:#39d9ff}"
            "QMenu{background:#111927;border:1px solid #26354b}QMenu::item:selected{background:#182438}"
            "QSlider::groove:horizontal{height:5px;background:#26354b;border-radius:2px}"
            "QSlider::sub-page:horizontal{background:#39d9ff;border-radius:2px}"
            "QSlider::handle:horizontal{background:#39d9ff;width:13px;margin:-5px 0;border-radius:6px}");

        auto *root = new QWidget(this);
        auto *layout = new QVBoxLayout(root);

        top_ = new QWidget;
        auto *top = new QHBoxLayout(top_);
        top->setContentsMargins(0, 0, 0, 0);
        top->addWidget(new QLabel("<b style='font-size:18px;color:#39d9ff'>Plyra</b>"));
        top->addStretch();
        button(top, "Open file…", "Open media files (Ctrl+O)", [this] { openFiles(); });
        button(top, "Open folder…", "Play every media file in a folder", [this] { openFolder(); });
        button(top, "Open URL…", "Play a network stream (Ctrl+U)", [this] { openUrl(); });
        layout->addWidget(top_);

        auto *middle = new QHBoxLayout;
        side_ = new QWidget;
        side_->setFixedWidth(240);
        auto *side = new QVBoxLayout(side_);
        side->setContentsMargins(0, 0, 0, 0);
        search_ = new QLineEdit;
        search_->setPlaceholderText("Search list");
        listTitle_ = new QLabel;
        list_ = new QListWidget;
        side->addWidget(search_);
        side->addWidget(listTitle_);
        side->addWidget(list_, 1);
        middle->addWidget(side_);

        video_ = new QWidget;
        video_->setAttribute(Qt::WA_DontCreateNativeAncestors);
        video_->setAttribute(Qt::WA_NativeWindow);
        video_->setStyleSheet("background:#000");
        video_->setMinimumSize(320, 200);
        video_->installEventFilter(this);
        auto *hint = new QVBoxLayout(video_);
        empty_ = new QLabel("Open a file, drop one here, or pick a recent item");
        empty_->setAlignment(Qt::AlignCenter);
        empty_->setWordWrap(true);
        empty_->setStyleSheet("color:#91a0b5;background:transparent");
        hint->addWidget(empty_);
        middle->addWidget(video_, 1);
        layout->addLayout(middle, 1);

        bottom_ = new QWidget;
        auto *bottom = new QVBoxLayout(bottom_);
        bottom->setContentsMargins(0, 0, 0, 0);
        title_ = new QLabel("Nothing playing");
        title_->setSizePolicy(QSizePolicy::Ignored, QSizePolicy::Preferred);
        bottom->addWidget(title_);
        auto *seekRow = new QHBoxLayout;
        elapsed_ = new QLabel("00:00");
        duration_ = new QLabel("00:00");
        seek_ = new SeekSlider;
        seekRow->addWidget(elapsed_);
        seekRow->addWidget(seek_, 1);
        seekRow->addWidget(duration_);
        bottom->addLayout(seekRow);

        auto *controls = new QHBoxLayout;
        button(controls, "Prev", "Previous file", [this] { step(-1); });
        button(controls, "−10s", "Back 10 seconds (Left)", [this] { seekBy(-10000); });
        play_ = button(controls, "Play", "Play or pause (Space)", [this] { togglePlay(); });
        button(controls, "+10s", "Forward 10 seconds (Right)", [this] { seekBy(10000); });
        button(controls, "Next", "Next file", [this] { step(1); });
        controls->addStretch();
        button(controls, "Audio", "Audio track, external audio and delay", [this] { trackMenu(false); });
        button(controls, "Subtitles", "Subtitle track, external file and delay", [this] { trackMenu(true); });
        auto *speed = new QComboBox;
        speed->setToolTip("Playback speed");
        for (double v : {0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0}) speed->addItem(QString::number(v) + "×", v);
        speed->setCurrentIndex(3);
        connect(speed, &QComboBox::currentIndexChanged, this, [this, speed] {
            rate_ = speed->currentData().toFloat();
            if (player_) libvlc_media_player_set_rate(player_, rate_);
        });
        controls->addWidget(speed);
        auto *aspect = new QComboBox;
        aspect->setToolTip("Aspect ratio");
        aspect->addItem("Fit", "");
        for (const char *ratio : {"16:9", "4:3", "21:9", "1:1"}) aspect->addItem(ratio, ratio);
        connect(aspect, &QComboBox::currentIndexChanged, this, [this, aspect] {
            const auto ratio = aspect->currentData().toString().toUtf8();
            if (player_) libvlc_video_set_aspect_ratio(player_, ratio.isEmpty() ? nullptr : ratio.constData());
        });
        controls->addWidget(aspect);
        volume_ = new QSlider(Qt::Horizontal);
        volume_->setRange(0, 125);
        volume_->setFixedWidth(90);
        volume_->setToolTip("Volume (Up/Down)");
        volume_->setValue(QSettings().value("volume", 90).toInt());
        connect(volume_, &QSlider::valueChanged, this, [this](int v) {
            if (player_) libvlc_audio_set_volume(player_, v);
            QSettings().setValue("volume", v);
        });
        controls->addWidget(volume_);
        button(controls, "⛶", "Fullscreen (F)", [this] { toggleFullscreen(); });
        bottom->addLayout(controls);
        layout->addWidget(bottom_);
        setCentralWidget(root);

        connect(seek_, &QSlider::sliderMoved, this, [this](int p) {
            if (player_ && libvlc_media_player_get_length(player_) > 0) libvlc_media_player_set_position(player_, p / 1000.0f);
        });
        connect(search_, &QLineEdit::textChanged, this, [this](const QString &text) {
            for (int i = 0; i < list_->count(); ++i)
                list_->item(i)->setHidden(!list_->item(i)->text().contains(text, Qt::CaseInsensitive));
        });
        connect(list_, &QListWidget::itemActivated, this, [this](QListWidgetItem *item) {
            const auto source = item->data(Qt::UserRole).toString();
            if (queue_.size() > 1 && queue_.contains(source)) playIndex(queue_.indexOf(source));
            else open({source});
        });

        shortcut(Qt::Key_Space, [this] { togglePlay(); });
        shortcut(Qt::Key_Left, [this] { seekBy(-10000); });
        shortcut(Qt::Key_Right, [this] { seekBy(10000); });
        shortcut(Qt::Key_Up, [this] { volume_->setValue(volume_->value() + 5); });
        shortcut(Qt::Key_Down, [this] { volume_->setValue(volume_->value() - 5); });
        shortcut(Qt::Key_F, [this] { toggleFullscreen(); });
        shortcut(Qt::Key_Escape, [this] { if (isFullScreen()) toggleFullscreen(); });
        shortcut(QKeySequence("Ctrl+O"), [this] { openFiles(); });
        shortcut(QKeySequence("Ctrl+U"), [this] { openUrl(); });
        shortcut(QKeySequence("Ctrl+Q"), [this] { close(); });
    }

    void status(const QString &text) { statusBar()->showMessage(text, 5000); }

    void playIndex(int index) {
        if (!player_ || index < 0 || index >= queue_.size()) return;
        savePosition();
        index_ = index;
        const auto source = queue_[index];
        if (!isUrl(source) && !QFileInfo(source).isReadable()) {
            QMessageBox::warning(this, "Plyra", "The file is missing or cannot be read:\n" + source);
            return;
        }
        auto *media = createMedia(vlc_, source);
        if (!media) {
            QMessageBox::warning(this, "Plyra", "This media source could not be opened.");
            return;
        }
        const qint64 resume = QSettings().value("position/" + hash(source), 0).toLongLong();
        if (resume > 0) libvlc_media_add_option(media, (":start-time=" + QString::number(resume / 1000.0, 'f', 3)).toUtf8().constData());
        current_ = source;
        errorShown_ = false;
        libvlc_media_player_set_media(player_, media);
        libvlc_media_release(media);
        libvlc_media_player_play(player_);
        libvlc_media_player_set_rate(player_, rate_);
        libvlc_audio_set_volume(player_, volume_->value());
        empty_->hide();
        title_->setText(displayName(source));
        setWindowTitle(displayName(source) + " — Plyra");
        remember(source);
        if (queue_.size() > 1) showQueue(); else showHistory();
    }

    static QString hash(const QString &source) {
        return QString::fromLatin1(QCryptographicHash::hash(historyKey(source).toUtf8(), QCryptographicHash::Sha1).toHex());
    }

    void savePosition() {
        if (!player_ || current_.isEmpty()) return;
        const qint64 time = libvlc_media_player_get_time(player_);
        const qint64 length = libvlc_media_player_get_length(player_);
        if (time < 0) return;
        const bool worth = time > 3000 && (length <= 0 || time < length - 5000);
        QSettings().setValue("position/" + hash(current_), worth ? time : 0);
    }

    void remember(const QString &source) {
        QSettings settings;
        auto recent = settings.value("recent").toStringList();
        recent.removeAll(historyKey(source));
        recent.prepend(historyKey(source));
        settings.setValue("recent", recent.mid(0, 30));
    }

    void fillList(const QString &title, const QStringList &sources) {
        listTitle_->setText(title);
        list_->clear();
        for (const auto &source : sources) {
            auto *item = new QListWidgetItem(displayName(source), list_);
            item->setData(Qt::UserRole, source);
            item->setToolTip(historyKey(source));
            if (source == current_) list_->setCurrentItem(item);
        }
        search_->clear();
    }

    void showHistory() { fillList("Recently played", QSettings().value("recent").toStringList()); }
    void showQueue() { fillList("Playlist", queue_); }

    void openFiles() {
        const auto filter = "Media files (*." + kMediaExtensions.join(" *.") + ");;All files (*)";
        open(QFileDialog::getOpenFileNames(this, "Open media", QString(), filter));
    }

    void openFolder() {
        const auto folder = QFileDialog::getExistingDirectory(this, "Open folder");
        if (folder.isEmpty()) return;
        QStringList filters;
        for (const auto &e : kMediaExtensions) filters << "*." + e;
        QStringList files;
        for (const auto &info : QDir(folder).entryInfoList(filters, QDir::Files, QDir::Name | QDir::IgnoreCase))
            files << info.absoluteFilePath();
        if (files.isEmpty()) status("No media files in that folder");
        open(files);
    }

    void openUrl() {
        bool ok = false;
        const auto value = QInputDialog::getText(this, "Open network media", "HTTP(S), RTSP, FTP or SMB URL:",
                                                 QLineEdit::Normal, QString(), &ok).trimmed();
        if (!ok || value.isEmpty()) return;
        if (!isUrl(value)) {
            QMessageBox::information(this, "Plyra", "Enter a full URL, for example https://… or smb://…");
            return;
        }
        open({value});
    }

    void togglePlay() {
        if (!player_) return;
        if (current_.isEmpty()) { openFiles(); return; }
        const auto state = libvlc_media_player_get_state(player_);
        if (state == libvlc_Playing) libvlc_media_player_set_pause(player_, 1);
        else if (state == libvlc_Ended || state == libvlc_Stopped || state == libvlc_Error) playIndex(index_);
        else libvlc_media_player_play(player_);
    }

    void seekBy(qint64 delta) {
        if (!player_ || !libvlc_media_player_is_seekable(player_)) return;
        libvlc_media_player_set_time(player_, qMax<qint64>(0, libvlc_media_player_get_time(player_) + delta));
    }

    void step(int direction) {
        const int target = index_ + direction;
        if (target >= 0 && target < queue_.size()) playIndex(target);
        else status(direction > 0 ? "No next file" : "No previous file");
    }

    void trackMenu(bool subtitle) {
        if (!player_) return;
        QMenu menu(this);
        auto *tracks = subtitle ? libvlc_video_get_spu_description(player_) : libvlc_audio_get_track_description(player_);
        const int selected = subtitle ? libvlc_video_get_spu(player_) : libvlc_audio_get_track(player_);
        for (auto *t = tracks; t; t = t->p_next) {
            const int id = t->i_id;
            auto *action = menu.addAction(QString::fromUtf8(t->psz_name ? t->psz_name : "Track"), this, [this, subtitle, id] {
                const bool ok = subtitle ? libvlc_video_set_spu(player_, id) == 0 : libvlc_audio_set_track(player_, id) == 0;
                if (!ok) status("Could not switch track");
            });
            action->setCheckable(true);
            action->setChecked(id == selected);
        }
        if (tracks) libvlc_track_description_list_release(tracks);
        else menu.addAction(current_.isEmpty() ? "Nothing playing" : "No tracks")->setEnabled(false);
        menu.addSeparator();
        menu.addAction(subtitle ? "Load subtitle file…" : "Add audio file…", this, [this, subtitle] {
            const auto path = QFileDialog::getOpenFileName(this, subtitle ? "Load subtitle" : "Add external audio", QString(),
                subtitle ? "Subtitles (*.srt *.ass *.ssa *.vtt *.sub);;All files (*)"
                         : "Audio (*.aac *.ac3 *.m4a *.mp3 *.flac *.wav *.ogg *.opus);;All files (*)");
            attachExternal(path, subtitle ? libvlc_media_slave_type_subtitle : libvlc_media_slave_type_audio);
        });
        menu.addAction("Delay…", this, [this, subtitle] {
            const int64_t now = subtitle ? libvlc_video_get_spu_delay(player_) : libvlc_audio_get_delay(player_);
            bool ok = false;
            const int ms = QInputDialog::getInt(this, "Delay", "Milliseconds (negative = earlier):",
                                                static_cast<int>(now / 1000), -600000, 600000, 100, &ok);
            if (!ok) return;
            if (subtitle) libvlc_video_set_spu_delay(player_, ms * 1000LL);
            else libvlc_audio_set_delay(player_, ms * 1000LL);
        });
        menu.exec(QCursor::pos());
    }

    void toggleFullscreen() {
        const bool full = !isFullScreen();
        top_->setVisible(!full);
        side_->setVisible(!full);
        bottom_->setVisible(!full);
        statusBar()->setVisible(!full);
        centralWidget()->layout()->setContentsMargins(full ? QMargins() : QMargins(9, 9, 9, 9));
        if (full) showFullScreen(); else showNormal();
    }

    void refresh() {
        const auto state = libvlc_media_player_get_state(player_);
        play_->setText(state == libvlc_Playing ? "Pause" : "Play");
        if (current_.isEmpty()) return;
        if (state == libvlc_Error && !errorShown_) {
            errorShown_ = true;
            QMessageBox::warning(this, "Plyra", "Playback failed. The file may be damaged, the format unsupported, "
                                                "or the server unreachable.");
            return;
        }
        if (state == libvlc_Ended) {
            QSettings().setValue("position/" + hash(current_), 0);
            if (index_ + 1 < queue_.size()) playIndex(index_ + 1);
            return;
        }
        const auto length = libvlc_media_player_get_length(player_);
        const auto time = libvlc_media_player_get_time(player_);
        elapsed_->setText(formatTime(time));
        duration_->setText(formatTime(length));
        if (length > 0 && !seek_->isSliderDown()) seek_->setValue(static_cast<int>(time * 1000 / length));
    }

    libvlc_instance_t *vlc_ = nullptr;
    libvlc_media_player_t *player_ = nullptr;
    QWidget *video_ = nullptr, *top_ = nullptr, *side_ = nullptr, *bottom_ = nullptr;
    QLabel *title_ = nullptr, *elapsed_ = nullptr, *duration_ = nullptr, *empty_ = nullptr, *listTitle_ = nullptr;
    QLineEdit *search_ = nullptr;
    QListWidget *list_ = nullptr;
    QPushButton *play_ = nullptr;
    QSlider *seek_ = nullptr, *volume_ = nullptr;
    QStringList queue_;
    QString current_;
    int index_ = 0;
    float rate_ = 1.0f;
    bool errorShown_ = false;
};

// `plyra --selftest MEDIA REPORT [SUBTITLE]` proves that the packaged app can start its window, load the
// libVLC plugins and decode MEDIA. Output devices are dummies so it also runs on CI machines.
static void runSelfTest(PlyraWindow &window, const QStringList &args) {
    const auto media = args.value(2);
    const auto reportPath = args.value(3);
    const auto subtitle = args.value(4);
    auto finish = [reportPath](bool ok, const QString &detail) {
        QFile report(reportPath);
        if (report.open(QIODevice::WriteOnly))
            report.write(QString("%1 %2\n").arg(ok ? "PASS" : "FAIL", detail).toUtf8());
        report.close();
        QApplication::exit(ok ? 0 : 1);
    };
    if (!window.ready()) { finish(false, "libVLC did not initialise (plugins missing?)"); return; }
    window.open({media});
    auto *player = window.player();
    QTimer::singleShot(2500, &window, [&window, player, subtitle, finish] {
        const int before = libvlc_video_get_spu_count(player);
        if (!subtitle.isEmpty()) window.attachExternal(subtitle, libvlc_media_slave_type_subtitle);
        QTimer::singleShot(3500, &window, [player, subtitle, before, finish] {
            const auto time = libvlc_media_player_get_time(player);
            const auto state = libvlc_media_player_get_state(player);
            const int audio = libvlc_audio_get_track_count(player);
            const int spu = libvlc_video_get_spu_count(player);
            const bool ok = state == libvlc_Playing && time > 1500 && (subtitle.isEmpty() || spu > before);
            finish(ok, QString("state=%1 time=%2 audio=%3 spu=%4->%5").arg(state).arg(time).arg(audio).arg(before).arg(spu));
        });
    });
}

int main(int argc, char **argv) {
#if defined(Q_OS_LINUX)
    // libVLC 3 embeds video into an X11 window, so use XWayland on Wayland sessions.
    if (qEnvironmentVariableIsEmpty("QT_QPA_PLATFORM")) qputenv("QT_QPA_PLATFORM", "xcb");
#endif
    QApplication app(argc, argv);
    QApplication::setOrganizationName("SimBuild");
    QApplication::setApplicationName("Plyra");
    std::setlocale(LC_NUMERIC, "C");
#if defined(Q_OS_WIN)
    // Portable package layout: plugins\ sits next to plyra.exe.
    const auto plugins = QCoreApplication::applicationDirPath() + "/plugins";
    if (QDir(plugins).exists()) qputenv("VLC_PLUGIN_PATH", QDir::toNativeSeparators(plugins).toLocal8Bit());
#elif defined(Q_OS_LINUX)
    // AppImage layout: the bundled VLC plugins live inside the mounted image.
    const auto bundled = qEnvironmentVariable("APPDIR") + "/usr/lib/vlc/plugins";
    if (!qEnvironmentVariableIsEmpty("APPDIR") && QDir(bundled).exists()) qputenv("VLC_PLUGIN_PATH", QFile::encodeName(bundled));
#endif
    const auto args = QApplication::arguments();
    const bool selfTest = args.value(1) == "--selftest";
    QStringList vlcArgs{"--no-video-title-show", "--network-caching=1000"};
    if (selfTest) {
        QStandardPaths::setTestModeEnabled(true);
        QApplication::setApplicationName("PlyraSelfTest");
        vlcArgs << "--aout=dummy" << "--vout=dummy";
    }
    PlyraWindow window(vlcArgs);
    window.show();
    if (selfTest) {
        runSelfTest(window, args);
    } else if (!window.ready()) {
        QMessageBox::critical(&window, "Plyra", "The VLC playback engine could not start. Reinstall Plyra, "
                                                "or install VLC if you use the Linux package.");
        return 1;
    } else if (args.size() > 1) {
        window.open(args.mid(1));
    }
    return app.exec();
}

#include "main.moc"
