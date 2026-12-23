#!/usr/bin/env python3
"""Write the templates in assets/cards."""
import json
from pathlib import Path

OUT = Path(__file__).resolve().parents[1] / 'assets/cards'


def text(value, **more):
    return {'type': 'text', 'text': value, **more}


def icon(name, size, color, **more):
    return {'type': 'icon', 'icon': name, 'size': size, 'color': color, **more}


def link(command, *args):
    """A tap that runs one of the plugin's commands. Its arguments end up in the app log: never pass a digit."""
    path = f"='ks://plugin/alarmo-panel/{command}/' + encode(p.id)" + ''.join(f" + '/' + encode({a})" for a in args)
    return {'action': 'navigate', 'navigation_path': path}


def key(content, tap, enabled, fill):
    return {
        'type': 'box', 'width': '=ks', 'height': '=ks', 'radius': '=ks / 2', 'align': 'center', 'fill': fill,
        'opacity': f'={enabled} ? 1 : 0.35', 'tap': tap, 'child': content,
    }


def digit(item):
    return key(text(f'={item}.label', size='=ks * 0.4', weight='medium'), link('key', f'{item}.token'),
               "p.code == 'number'", '=alpha(skin.text, 0.07)')


# With the keypad in a window, the plugin opens it for the mode touched.
WINDOW = "config.keypad == 'popup' && p.code == 'number'"


def mode_button():
    """Drawn twice: one asks for a text code in a dialog, the other runs the command or opens the keypad."""
    content = {
        'type': 'column', 'gap': 4, 'justify': 'center', 'children': [
            {'type': 'row', 'justify': 'center', 'gap': 3, 'children': [
                {'type': 'spacer', 'size': '=dot ? 7 : 0'},
                icon("=len(own.icon) > 0 ? own.icon : m.icon", '=bs * 0.36', "=m.on ? '#ffffff' : skin.text"),
                {'type': 'box', 'visible': '=dot', 'width': 7, 'height': 7, 'radius': 4, 'fill': "=m.ready ? 'green' : 'red'"},
            ]},
            text("=len(own.label) > 0 ? own.label : m.label", size='=size.state', weight='medium', align='center',
                 color="=m.on ? '#ffffff' : skin.text"),
        ],
    }
    common = {
        'type': 'box', 'height': '=bs', 'radius': 14, 'padding': [4, 4], 'align': 'center',
        'fill': '=m.on ? accent : alpha(skin.text, 0.07)', 'child': content,
    }
    ask_code, run = (link(command, 'm.state', *more)['navigation_path'][1:]
                     for command, more in (('ask', ('ks',)), ('mode', ())))
    press = {'action': 'navigate', 'navigation_path': f'={WINDOW} ? {ask_code} : {run}'}
    ask = {
        'action': 'perform-action',
        'input': {'type': 'text', 'title': '=t.code', 'required': True},
    }
    # Home Assistant refuses keys a service does not know, so disarming has data of its own.
    arm = {**ask, 'perform_action': "=p.domain + '.arm'", 'data': {
        'entity_id': '=p.id', 'code': '=value', 'mode': '=m.state', 'skip_delay': '=p.skip_delay', 'force': '=p.force'}}
    disarm = {**ask, 'perform_action': "=p.domain + '.disarm'", 'data': {'entity_id': '=p.id', 'code': '=value'}}
    return {
        'type': 'column', 'align': 'stretch',
        'let': {
            'own': '=find(rows, r => r.state == m.state)',
            'dot': '=config.show_ready && m.ready != null',
        },
        'children': [
            {**common, 'visible': "=p.code != 'text'", 'tap': press},
            {**common, 'visible': "=p.code == 'text' && m.state != 'disarmed'", 'tap': arm},
            {**common, 'visible': "=p.code == 'text' && m.state == 'disarmed'", 'tap': disarm},
        ],
    }


def chip(option):
    on = f'p.{option}'
    return {
        'type': 'box', 'flex': 1, 'radius': 12, 'padding': [10, 8], 'align': 'center',
        'fill': f'={on} ? alpha(accent, 0.22) : alpha(skin.text, 0.05)', 'tap': link('option', f"'{option}'"),
        'child': {'type': 'row', 'gap': 6, 'fill': True, 'children': [
            icon(f"={on} ? 'mdi:check-circle' : 'mdi:circle-outline'", '=size.name * 1.2', f'={on} ? accent : skin.muted'),
            text(f'=t.{option}', size='=size.state', flex=1),
        ]},
    }


def template():
    pad = "config.keypad == 'always' ? p.code != 'text' : config.keypad == 'auto' && p.code == 'number'"
    header = {'type': 'row', 'gap': '=size.pad', 'fill': True, 'children': [
        {'type': 'stack', 'width': 56, 'height': 56, 'children': [
            {'type': 'arc', 'size': 56, 'width': 4, 'start': 270, 'sweep': 360, 'color': '=accent',
             'track': '=alpha(accent, 0.2)', 'value': '=p.deadline > 0 && p.duration > 0 ? left / p.duration : 1'},
            icon("=len(card_row.icon) > 0 ? card_row.icon : card.icon", 26, '=accent', visible='=left <= 0'),
            text('=left', size=20, weight='semibold', color='=accent', align='center', visible='=left > 0'),
        ]},
        {'type': 'column', 'flex': 1, 'align': 'start', 'gap': 2, 'children': [
            text("=len(config.name) > 0 ? config.name : card.name", size='=size.title', weight='medium'),
            text("=len(card_row.state_label) > 0 ? card_row.state_label : card.state", size='=size.name', color='=accent'),
        ]},
    ]}
    sensor = {'type': 'box', 'radius': 10, 'padding': [6, 10], 'fill': '=alpha(skin.text, 0.06)', 'child': {
        'type': 'row', 'gap': 8, 'fill': True, 'children': [
            icon('=icon(s)', '=size.name * 1.3', '=tone'),
            text("=name(s) ?? s", size='=size.state', flex=1),
            text('=text(s)', size='=size.state', color='skin.muted'),
        ]}}
    notice = {
        'type': 'box', 'radius': 14, 'padding': 12, 'fill': '=alpha(tone, 0.12)',
        'visible': "=p.notice == 'bypassed' ? config.show_bypassed : config.show_messages && "
                   "(p.notice == 'triggered' && config.triggering == 'card' || p.notice == 'blocking' && config.blocking == 'card')",
        'let': {'tone': "=color(p.notice == 'bypassed' ? 'amber' : 'red')"},
        'child': {'type': 'column', 'gap': 10, 'align': 'stretch', 'children': [
            {'type': 'row', 'gap': 8, 'children': [
                icon('mdi:alert', '=size.name * 1.4', '=tone'),
                text('=p.notice_text', flex=1, size='=size.name', weight='medium', max_lines=2),
            ]},
            {'type': 'repeat', 'items': '=p.sensors', 'as': 's', 'gap': 6, 'template': sensor},
            {'type': 'box', 'visible': '=p.can_force', 'radius': 12, 'padding': [12, 12], 'align': 'center',
             'fill': '=tone', 'tap': link('forceArm', "config.keypad == 'popup' ? 'popup' : 'card'", 'ks'), 'child': text('=t.force_retry', color='#ffffff', weight='medium')},
        ]},
    }
    see = {'type': 'box', 'visible': "=config.show_messages && p.notice == 'triggered' && config.triggering == 'popup'",
           'radius': 12, 'padding': [12, 12], 'align': 'center', 'fill': "=alpha(color('red'), 0.14)", 'tap': link('sensors'),
           'child': text('=t.see_sensors', color='red', weight='medium')}
    # More than four buttons go on two lines, so their names stay readable on a phone.
    split = '(len(buttons) > 4 ? 3 : len(buttons))'

    def button_row(items):
        return {'type': 'repeat', 'items': items, 'as': 'm', 'direction': 'row', 'fill': True, 'gap': 8,
                'template': mode_button()}
    buttons = {'type': 'column', 'gap': 8, 'align': 'stretch', 'children': [
        button_row(f'=slice(buttons, 0, {split})'),
        {**button_row(f'=slice(buttons, {split})'), 'visible': '=len(buttons) > 4'},
    ]}
    options = {'type': 'row', 'gap': 8, 'fill': True, 'visible': '=config.show_options && !p.armed',
               'children': [chip('skip_delay'), chip('force')]}
    error = text('=p.error', visible="=p.error != ''", size='=size.name', weight='medium', align='center', color='red')
    keypad = {'type': 'column', 'gap': 12, 'visible': f'={pad}', 'children': [
        text("=p.mask == '' ? t.code : p.mask", size='=p.mask == \'\' ? size.name : 26', align='center',
             color="=p.mask == '' ? skin.muted : skin.text", line_height="=p.mask == '' ? 30 / size.name : 30 / 26"),
        *({'type': 'row', 'gap': 16, 'children': [digit(f'p.keys[{row}][{column}]') for column in range(3)]}
          for row in range(3)),
        {'type': 'row', 'gap': 16, 'children': [
            key(icon('mdi:close', '=ks * 0.42', 'red'), link('erase', "'all'"), "p.mask != ''", "=alpha(color('red'), 0.1)"),
            digit('p.zero'),
            key(icon('mdi:backspace-outline', '=ks * 0.4', 'skin.text'), link('erase', "'last'"), "p.mask != ''",
                '=alpha(skin.text, 0.07)'),
        ]},
    ]}
    return {
        'type': 'box', 'padding': '=size.pad + 2',
        # A touch that misses a key must not open anything.
        'tap': {'action': 'none'},
        'let': {
            't': '=data.alarmo.t',
            'p': '=find(data.alarmo.panels, x => x.id == config.entity)',
            'rows': '=filter(config.modes, r => r.state != null)',
            'card_row': '=find(rows, r => r.state == p.state)',
            'color_row': "=find(rows, r => r.state == p.state && len(r.color) > 0 && upper(r.color) != '#FFFFFF')",
            'accent': '=color(color_row.color) ?? card.color',
            'left': '=p.deadline > 0 ? (now.second >= 0 ? max(0, ceil((p.deadline - now.ms) / 1000)) : 0) : 0',
            'picked': "=filter(rows, r => r.state == 'disarmed' || slice(r.state, 0, 6) == 'armed_')",
            'all': '=len(picked) > 0 ? filter(map(picked, r => find(p.modes, m => m.state == r.state)), m => m != null) : p.modes',
            'buttons': "=filter(all, m => !any(picked, r => r.state == m.state && (r.show == 'disarmed' && p.armed || r.show == 'armed' && !p.armed)))",
            'ks': '=config.key_size ?? 56',
            'bs': '=config.button_size ?? 64',
        },
        'child': {'type': 'column', 'align': 'stretch', 'children': [
            {'type': 'row', 'gap': 10, 'visible': "=p == null || p.problem != ''", 'children': [
                icon('mdi:shield-alert-outline', 28, 'skin.muted'),
                text("=p == null ? (t.no_entity ?? 'Alarmo…') : p.problem", flex=1, max_lines=3, color='skin.muted'),
            ]},
            {'type': 'column', 'gap': 14, 'align': 'stretch', 'visible': "=p != null && p.problem == ''",
             'children': [header, notice, see, buttons, options, error, keypad]},
        ]},
    }


def house_button():
    """Drawn twice: one asks before it changes the mode."""
    content = {'type': 'column', 'gap': 4, 'justify': 'center', 'children': [
        icon("=m.busy ? 'mdi:loading' : len(own.icon) > 0 ? own.icon : m.icon", '=bs * 0.36', '=tint',
             spin={'speed': 240, 'while': '=m.busy'}),
        text('=len(own.label) > 0 ? own.label : m.name', size='=size.state', weight='medium', align='center'),
    ]}
    common = {'type': 'box', 'height': '=bs', 'radius': 14, 'padding': [4, 4], 'align': 'center',
              'fill': '=m.on ? alpha(tint, 0.24) : alpha(skin.text, 0.07)',
              'border': "=m.on || m.busy ? tint : 'transparent'", 'border_width': 2, 'child': content}
    tap = {'action': 'navigate', 'navigation_path': "='ks://plugin/alarmo-panel/house/' + encode(m.id)"}
    asks = "(config.confirm == 'always' && !m.on || (config.confirm ?? 'disarm') == 'disarm' && m.disarms)"
    # An empty place keeps its width, so the last row lines up with the others.
    return {'type': 'column', 'align': 'stretch', 'let': {'m': '=shown[line * cols + place]'}, 'children': [{
        'type': 'column', 'align': 'stretch', 'visible': '=m != null',
        'let': {
            'own': '=find(rows, r => lower(r.name) == lower(m.name))',
            'tint': "=(len(own.color) > 0 && upper(own.color) != '#FFFFFF' ? color(own.color) : color(m.color)) ?? skin.primary",
        },
        'children': [
            {**common, 'visible': f'=!{asks}', 'tap': tap},
            {**common, 'visible': f'={asks}', 'tap': {**tap, 'confirmation': {'text': '=m.ask'}}},
        ],
    }]}


def house_template():
    header = {'type': 'row', 'gap': '=size.pad', 'fill': True, 'visible': '=config.show_header', 'children': [
        {'type': 'box', 'width': 48, 'height': 48, 'radius': 24, 'align': 'center', 'fill': '=alpha(accent, 0.2)',
         'child': icon('=len(card_row.icon) > 0 ? card_row.icon : h.icon', 26, '=accent')},
        {'type': 'column', 'flex': 1, 'align': 'start', 'gap': 2, 'children': [
            text('=len(config.name) > 0 ? config.name : t.house_title', size='=size.name', color='skin.muted'),
            text("=h.changing != '' ? h.changing : len(card_row.label) > 0 ? card_row.label : h.name", size='=size.title', weight='medium'),
        ]},
        # Reading the minute draws it again as time passes.
        text("=now.minute >= 0 ? ago(h.since) : ''", size='=size.state', color='skin.muted',
             visible="=config.show_since && h.since != null && h.changing == ''"),
    ]}
    sensor = {'type': 'row', 'gap': 8, 'fill': True, 'children': [
        icon('=icon(s)', '=size.name * 1.3', '=tone'),
        text('=name(s) ?? s', size='=size.state', flex=1),
        text('=text(s)', size='=size.state', color='skin.muted'),
    ]}
    message = {'type': 'box', 'radius': 14, 'padding': 12, 'visible': "=h.message != ''", 'fill': '=alpha(tone, 0.12)',
               'let': {'tone': "=color(h.bad ? 'red' : 'amber')"},
               'child': {'type': 'column', 'gap': 10, 'align': 'stretch', 'children': [
                   {'type': 'row', 'gap': 8, 'fill': True, 'children': [
                       icon("=h.bad ? 'mdi:alert' : 'mdi:information-outline'", '=size.name * 1.4', '=tone'),
                       text('=h.message', flex=1, size='=size.name', weight='medium', max_lines=4),
                   ]},
                   {'type': 'repeat', 'items': '=h.sensors', 'as': 's', 'gap': 8, 'template': sensor},
               ]}}
    grid = {'type': 'repeat', 'items': '=filter(tens, i => i * cols < len(shown))', 'as': 'line', 'gap': 8, 'template': {
        'type': 'repeat', 'items': '=slice(tens, 0, cols)', 'as': 'place', 'direction': 'row', 'fill': True, 'gap': 8,
        'template': house_button()}}
    return {
        'type': 'box', 'padding': '=size.pad + 2',
        'tap': {'action': 'none'},
        'let': {
            't': '=data.alarmo.t',
            'h': '=data.alarmo.house',
            'rows': '=filter(config.modes, r => len(r.name) > 0)',
            'shown': '=len(rows) > 0 ? filter(map(rows, r => find(h.modes, m => lower(m.name) == lower(r.name))), m => m != null) : h.modes',
            'tens': f'={list(range(36))}',
            'cols': '=min(config.columns ?? 3, max(1, len(shown)))',
            'bs': '=config.button_size ?? 64',
            'mode': '=find(h.modes, m => m.on)',
            'card_row': '=mode == null ? null : find(rows, r => lower(r.name) == lower(mode.name))',
            'accent': "=(len(card_row.color) > 0 && upper(card_row.color) != '#FFFFFF' ? color(card_row.color) : color(mode.color)) ?? skin.primary",
        },
        'child': {'type': 'column', 'align': 'stretch', 'children': [
            {'type': 'row', 'gap': 10, 'visible': "=h == null || h.problem != ''", 'children': [
                icon('mdi:home-switch', 28, 'skin.muted'),
                text("=h == null ? 'House Modes…' : h.problem", flex=1, max_lines=3, color='skin.muted'),
            ]},
            {'type': 'column', 'gap': 14, 'align': 'stretch', 'visible': "=h != null && h.problem == ''", 'children': [
                header, message, grid,
                text('=t.house_none', visible='=len(shown) == 0', max_lines=3, color='skin.muted'),
            ]},
        ]},
    }


OUT.mkdir(parents=True, exist_ok=True)
for name, card in (('alarmo', template()), ('house-modes', house_template())):
    (OUT / f'{name}.json').write_text(json.dumps(card, indent=1, ensure_ascii=False) + '\n', encoding='utf-8')
