const app = document.getElementById('app');
const messageBox = document.getElementById('message');
let pollTimer = null;
let messageTimer = null;
let renderId = 0;
let user = null;

const ROLES = {ADMIN: 'Администратор', SECRETARY: 'Секретарь', EMPLOYEE: 'Сотрудник'};
// Это только скрывает лишние кнопки. Права проверяет сервер.
const canEdit = () => user.role !== 'EMPLOYEE';
const isAdmin = () => user.role === 'ADMIN';

const STATUS = {
    CREATED: 'Создано', PROCESSING: 'Обрабатывается', COMPLETED: 'Готово', FAILED: 'Ошибка',
    DRAFT: 'Черновик', CONFIRMED: 'Подтверждено', REJECTED: 'Отклонено'
};

// Создаёт элемент. Текст вставляется только как текст, без HTML.
function el(tag, props = {}, ...children) {
    const node = document.createElement(tag);
    Object.assign(node, props);
    node.append(...children.flat().filter(c => c !== null && c !== undefined && c !== false));
    return node;
}

async function api(path, method = 'GET', body) {
    const options = {method, headers: {}};
    if (method !== 'GET') {
        // Токен защиты от CSRF меняется после входа и выхода, поэтому берём свежий.
        const csrf = await (await fetch('/api/auth/csrf')).json();
        options.headers[csrf.headerName] = csrf.token;
    }
    if (body instanceof FormData || body instanceof URLSearchParams) {
        options.body = body;
    } else if (body) {
        options.body = JSON.stringify(body);
        options.headers['Content-Type'] = 'application/json';
    }
    const response = await fetch('/api' + path, options);
    if (!response.ok) {
        // Сессия закончилась: возвращаемся на страницу входа.
        if (response.status === 401 && user) {
            user = null;
            render();
        }
        const error = await response.json().catch(() => ({}));
        throw Object.assign(new Error(error.message || error.error || 'Ошибка ' + response.status),
            {status: response.status});
    }
    return response.json();
}

function showMessage(text, ok = false) {
    messageBox.textContent = text;
    messageBox.className = ok ? 'ok' : '';
    messageBox.hidden = false;
    clearTimeout(messageTimer);
    messageTimer = setTimeout(() => messageBox.hidden = true, 6000);
}

// Выполняет действие, блокируя кнопку, чтобы не отправить его дважды.
async function run(button, action) {
    if (button) button.disabled = true;
    try {
        await action();
    } catch (e) {
        showMessage(e.message);
    } finally {
        if (button) button.disabled = false;
    }
}

function button(text, onClick, className = '') {
    const node = el('button', {type: 'button', textContent: text, className});
    node.onclick = () => run(node, onClick);
    return node;
}

function form(fields, submitText, onSubmit) {
    const submit = el('button', {textContent: submitText});
    const node = el('form', {className: 'grid'}, fields, submit);
    node.onsubmit = event => {
        event.preventDefault();
        run(submit, () => onSubmit(node));
    };
    return node;
}

function field(label, name, props = {}) {
    return el('label', {}, label, el('input', {name, ...props}));
}

function badge(status) {
    return el('span', {className: 'badge ' + status, textContent: STATUS[status] || status});
}

function section(title, ...children) {
    return el('section', {}, el('h2', {textContent: title}), ...children);
}

function stats(items) {
    return el('div', {className: 'stats'}, items.map(([label, value]) =>
        el('div', {className: 'stat'}, el('span', {textContent: label}), el('b', {textContent: value}))));
}

function table(headers, rows) {
    return el('table', {},
        el('tr', {}, headers.map(h => el('th', {textContent: h}))),
        rows.map(cells => el('tr', {}, cells.map(c => el('td', {}, c)))));
}

function formatDate(value) {
    return value ? new Date(value).toLocaleString('ru-RU', {dateStyle: 'short', timeStyle: 'short'}) : '';
}

function formatOffset(seconds) {
    const total = Math.floor(seconds);
    return [total / 3600, total % 3600 / 60, total % 60]
        .map(n => String(Math.floor(n)).padStart(2, '0')).join(':');
}

function employeeSelect(employees, selectedId, emptyText) {
    const select = el('select', {}, el('option', {value: '', textContent: emptyText}),
        employees.filter(e => e.active || e.id === selectedId).map(e =>
            el('option', {value: e.id, textContent: `${e.lastName} ${e.firstName}`})));
    select.value = selectedId ?? '';
    return select;
}

// ---------- Список совещаний ----------

async function meetingsPage() {
    const meetings = await api('/meetings');
    meetings.sort((a, b) => b.id - a.id);
    const create = form([
        field('Название', 'title', {required: true}),
        field('Описание', 'description'),
        field('Дата и время', 'meetingDate', {type: 'datetime-local'})
    ], 'Создать', async node => {
        const data = Object.fromEntries(new FormData(node));
        data.meetingDate = data.meetingDate || null;
        const meeting = await api('/meetings', 'POST', data);
        location.hash = '#/meetings/' + meeting.id;
    });
    return [
        el('h1', {textContent: 'Совещания'}),
        stats([
            ['Всего', meetings.length],
            ['Готово', meetings.filter(m => m.status === 'COMPLETED').length],
            ['Обрабатывается', meetings.filter(m => m.status === 'PROCESSING').length],
            ['С ошибкой', meetings.filter(m => m.status === 'FAILED').length]
        ]),
        canEdit() ? section('Новое совещание', create) : null,
        section('Все совещания', meetings.length
            ? table(['Название', 'Дата', 'Статус'], meetings.map(m => [
                el('a', {href: '#/meetings/' + m.id, textContent: m.title}),
                formatDate(m.meetingDate),
                badge(m.status)
            ]))
            : el('p', {textContent: 'Пока нет ни одного совещания.'}))
    ];
}

// ---------- Протокол ----------

async function meetingPage(id) {
    const [meeting, protocol, employees] = await Promise.all([
        api('/meetings/' + id), api(`/meetings/${id}/protocol`),
        canEdit() ? api('/employees') : []
    ]);
    const queued = meeting.status === 'CREATED' && meeting.audioUrl;
    const busy = queued || meeting.status === 'PROCESSING';
    if (busy) watch(id, meeting.status);

    return [
        el('h1', {textContent: protocol.title}),
        el('p', {className: 'row'}, formatDate(protocol.meetingDate), badge(protocol.status)),
        protocol.description ? el('p', {textContent: protocol.description}) : null,
        stats([
            ['Участники', protocol.speakers.length],
            ['Реплики', protocol.transcripts.length],
            ['Поручения', protocol.tasks.length],
            ['Ждут проверки', protocol.tasks.filter(t => t.status === 'DRAFT').length]
        ]),
        el('div', {className: 'columns'},
            el('div', {},
                protocol.status === 'COMPLETED' ? tasksSection(protocol, employees) : null),
            el('div', {},
                busy
                    ? section('Обработка', el('p', {textContent: queued
                            ? 'Запись в очереди. Страница обновится сама.'
                            : 'Идёт распознавание и анализ. Страница обновится сама.'}))
                    : canEdit() ? audioSection(meeting, protocol) : null,
                protocol.speakers.length ? speakersSection(protocol.speakers, employees) : null)),
        protocol.transcripts.length ? transcriptSection(protocol.transcripts) : null
    ];
}

// Ждёт смены статуса и только тогда перерисовывает страницу.
function watch(id, status) {
    const current = renderId;
    pollTimer = setTimeout(async () => {
        try {
            const meeting = await api('/meetings/' + id);
            if (current !== renderId) return;
            if (meeting.status !== status) return render();
        } catch (e) {
            if (current !== renderId) return;
            showMessage(e.message);
        }
        watch(id, status);
    }, 5000);
}

function audioSection(meeting, protocol) {
    const upload = form(
        [field('Аудиофайл', 'file', {type: 'file', accept: 'audio/*', required: true})],
        'Загрузить и обработать',
        async node => {
            if (protocol.transcripts.length && !confirm(
                'Прежняя расшифровка и поручения будут удалены, письма могут уйти повторно. Продолжить?')) {
                return;
            }
            await api(`/meetings/${meeting.id}/audio`, 'POST', new FormData(node));
            await render();
        });
    const retry = meeting.status === 'FAILED' && meeting.audioUrl
        ? el('p', {}, button('Повторить обработку', async () => {
            await api(`/meetings/${meeting.id}/retry`, 'POST');
            await render();
        }))
        : null;
    return section('Аудиозапись', retry, upload);
}

function speakersSection(speakers, employees) {
    const title = 'Участники (по голосам в записи)';
    if (!canEdit()) {
        return section(title, speakers.map(s =>
            el('p', {textContent: s.employeeName || s.displayName})));
    }
    return section(title, speakers.map(speaker => {
        const name = el('input', {value: speaker.displayName});
        const select = employeeSelect(employees, speaker.employeeId, 'Не сопоставлен');
        select.onchange = () => {
            const employee = employees.find(e => e.id === Number(select.value));
            if (employee) name.value = `${employee.lastName} ${employee.firstName}`;
        };
        return el('div', {className: 'row'}, name, select, button('Сохранить', async () => {
            await api('/speakers/' + speaker.id, 'PUT', {
                displayName: name.value,
                employeeId: select.value ? Number(select.value) : null
            });
            await render();
            showMessage('Участник сохранён', true);
        }, 'secondary'));
    }));
}

function tasksSection(protocol, employees) {
    if (!protocol.tasks.length) {
        return section('Поручения', el('p', {textContent: 'Поручения не найдены.'}));
    }
    const tasks = [...protocol.tasks].sort((a, b) => a.id - b.id);
    return section('Поручения', tasks.map(task => taskCard(task, protocol.transcripts, employees)));
}

function taskCard(task, transcripts, employees) {
    const source = transcripts.find(t => t.id === task.transcriptId);
    const details = [
        task.topic && 'Тема: ' + task.topic,
        task.territory && 'Территория: ' + task.territory,
        'Срок: ' + (task.deadline || 'не указан'),
        'Названо в речи: ' + (task.rawAssigneeText || 'не назван')
    ].filter(Boolean).join(' · ');

    let controls;
    if (task.status === 'DRAFT' && canEdit()) {
        const select = employeeSelect(employees.filter(e => e.active), task.employeeId, 'Ответственный не определён');
        const confirmButton = button('Подтвердить и отправить письмо', async () => {
            await api(`/tasks/${task.id}/confirm`, 'POST');
            await render();
            showMessage('Письмо отправлено', true);
        });
        confirmButton.hidden = !task.employeeId;
        select.onchange = () => run(select, async () => {
            if (!select.value) {
                select.value = task.employeeId ?? '';
                return;
            }
            await api(`/tasks/${task.id}/assignee`, 'PUT', {employeeId: Number(select.value)});
            await render();
        });
        controls = el('div', {className: 'row'}, select, confirmButton, button('Отклонить', async () => {
            await api(`/tasks/${task.id}/reject`, 'POST');
            await render();
        }, 'secondary'));
    } else {
        controls = el('div', {textContent: 'Ответственный: ' + (task.employeeName || 'не назначен')});
    }

    return el('div', {className: 'task'},
        el('div', {className: 'row'}, badge(task.status), el('strong', {textContent: task.text})),
        el('p', {className: 'muted', textContent: details}),
        source ? el('p', {}, button(`Показать реплику (${formatOffset(source.startOffset)})`, async () => {
            const line = document.getElementById('line-' + source.id);
            document.querySelectorAll('.highlight').forEach(n => n.classList.remove('highlight'));
            line.classList.add('highlight');
            line.scrollIntoView({behavior: 'smooth', block: 'center'});
        }, 'secondary')) : null,
        controls);
}

function transcriptSection(transcripts) {
    return section('Расшифровка', transcripts.map(t => el('div', {className: 'line', id: 'line-' + t.id},
        el('span', {className: 'muted', textContent: `[${formatOffset(t.startOffset)}] `}),
        el('strong', {textContent: t.speakerName}),
        el('span', {textContent: t.text}))));
}

// ---------- Сотрудники ----------

const EMPLOYEE_FIELDS = [
    ['lastName', 'Фамилия', true], ['firstName', 'Имя', true], ['patronymic', 'Отчество'],
    ['email', 'Email', true], ['position', 'Должность'], ['organization', 'Организация'],
    ['territory', 'Территория'], ['scope', 'Направление деятельности']
];

async function employeesPage() {
    const employees = await api('/employees');
    employees.sort((a, b) => a.lastName.localeCompare(b.lastName, 'ru'));
    const editor = el('div');

    function edit(employee) {
        const fields = EMPLOYEE_FIELDS.map(([name, label, required]) => field(label, name, {
            required: Boolean(required),
            type: name === 'email' ? 'email' : 'text',
            value: employee?.[name] ?? ''
        }));
        const active = el('input', {type: 'checkbox', name: 'active', checked: employee?.active ?? true});
        if (employee) fields.push(el('label', {}, 'Активен', active));
        const node = form(fields, 'Сохранить', async f => {
            const data = Object.fromEntries(new FormData(f));
            if (employee) {
                data.active = active.checked;
                await api('/employees/' + employee.id, 'PUT', data);
            } else {
                await api('/employees', 'POST', data);
            }
            await render();
            showMessage('Сотрудник сохранён', true);
        });
        editor.replaceChildren(section(employee ? 'Изменить сотрудника' : 'Новый сотрудник', node));
    }

    if (isAdmin()) edit(null);
    return [
        el('h1', {textContent: 'Сотрудники'}),
        editor,
        section('Справочник', table(['ФИО', 'Должность', 'Территория', 'Email', 'Активен', isAdmin() ? '' : null].filter(h => h !== null),
            employees.map(e => [
                [e.lastName, e.firstName, e.patronymic].filter(Boolean).join(' '),
                e.position || '',
                e.territory || '',
                e.email,
                e.active ? 'да' : 'нет',
                isAdmin() ? button('Изменить', async () => {
                    edit(e);
                    editor.scrollIntoView({behavior: 'smooth'});
                }, 'secondary') : null
            ].filter(cell => cell !== null))))
    ];
}

// ---------- Вход ----------

function loginPage() {
    const login = form([
        field('Логин', 'username', {required: true, autocomplete: 'username'}),
        field('Пароль', 'password', {type: 'password', required: true, autocomplete: 'current-password'})
    ], 'Войти', async node => {
        await api('/auth/login', 'POST', new URLSearchParams(new FormData(node)));
        messageBox.hidden = true;
        await render();
    });
    return el('div', {className: 'login'}, el('h1', {textContent: 'Протоколы совещаний'}), section('Вход', login));
}

function showAccount() {
    document.body.classList.toggle('guest', !user);
    const account = document.getElementById('account');
    if (!user) return account.replaceChildren();
    document.querySelector('nav a[href="#/employees"]').hidden = !canEdit();
    account.replaceChildren(
        el('div', {}, el('div', {textContent: user.username}),
            el('div', {className: 'muted', textContent: ROLES[user.role]})),
        button('Выйти', async () => {
            await api('/auth/logout', 'POST');
            user = null;
            messageBox.hidden = true;
            history.replaceState(null, '', location.pathname);
            await render();
        }, 'secondary'));
}

// ---------- Навигация ----------

async function render() {
    clearTimeout(pollTimer);
    const current = ++renderId;
    const [, page, id] = location.hash.split('/');
    document.querySelectorAll('nav a').forEach(a => a.classList.toggle('active',
        a.hash === (page === 'employees' ? '#/employees' : '#/meetings')));
    try {
        if (!user) {
            const me = await api('/auth/me').catch(e => {
                if (e.status !== 401) throw e;
                return null;
            });
            if (current !== renderId) return;
            user = me;
        }
        showAccount();
        if (!user) return app.replaceChildren(loginPage());
        const content = page === 'employees' && canEdit() ? await employeesPage()
            : page === 'meetings' && id ? await meetingPage(id)
                : await meetingsPage();
        if (current !== renderId) return;
        const scroll = window.scrollY;
        app.replaceChildren(...content.filter(Boolean));
        window.scrollTo(0, scroll);
    } catch (e) {
        if (current === renderId) showMessage(e.message);
    }
}

window.onhashchange = render;
render();
