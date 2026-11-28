# ============================================================================
# RPGForge Preload Script for mkxp-z (RPG Maker XP / VX / VX Ace)
# 1. Safe Win32API Android Compatibility Shim (prevents PC plugin crashes)
# 2. Non-blocking Local TCP IPC Server for Real-Time Live Cheats & Data Editor
# ============================================================================

require 'socket'
require 'json'

# --- 1. Win32API Compatibility Shim ---
unless defined?(RPGFORGE_WIN32_SHIM)
  RPGFORGE_WIN32_SHIM = true

  class Win32API
    def initialize(dll, func, import = [], export = 'l')
      @dll = dll.to_s.downcase
      @func = func.to_s
      @export = export.to_s
    end

    def call(*args)
      case @func
      when 'GetAsyncKeyState', 'GetKeyState'
        0
      when 'GetSystemMetrics'
        args[0] == 0 ? 640 : 480
      when 'FindWindow', 'FindWindowA', 'GetActiveWindow'
        1
      when 'ShowCursor'
        1
      when 'GetPrivateProfileString', 'GetPrivateProfileStringA'
        buf = args[3]
        default_val = args[2].to_s
        if buf.is_a?(String)
          buf.replace(default_val)
          return default_val.bytesize
        end
        0
      else
        @export.downcase == 'p' ? '' : 0
      end
    end
    alias Call call
  end
end

# --- 2. Live Cheat & Real-Time Data Editor IPC ---
module RPGForgeLive
  @state = {
    'godMode' => false,
    'infiniteMpTp' => false,
    'oneHitKill' => false,
    'noClip' => false,
    'noEncounters' => false,
    'forceSaveMenu' => false,
    'gameSpeed' => 1.0,
    'muted' => false,
    'lockedVariables' => {}
  }
  @server = nil
  @port = (ENV['RPGFORGE_IPC_PORT'] || '19485').to_i

  def self.start_ipc
    return if @server
    @server = TCPServer.new('127.0.0.1', @port)
  rescue => _e
    @server = nil
  end

  def self.poll_ipc
    return unless @server
    loop do
      client = @server.accept_nonblock
      line = client.gets
      if line
        req = JSON.parse(line) rescue {}
        resp = handle_command(req)
        client.puts(JSON.generate(resp))
      end
      client.close
    end
  rescue IO::WaitReadable, Errno::EAGAIN
    # No pending IPC command this frame
  rescue => _e
    # Keep engine stable
  end

  def self.tick_cheats
    if defined?($game_party) && $game_party
      members = $game_party.respond_to?(:members) ? $game_party.members : $game_party.actors
      members.each do |actor|
        next unless actor
        if @state['godMode']
          max_hp = actor.respond_to?(:mhp) ? actor.mhp : actor.maxhp
          actor.hp = max_hp if actor.hp < max_hp
        end
        if @state['infiniteMpTp']
          if actor.respond_to?(:mmp)
            actor.mp = actor.mmp if actor.mp < actor.mmp
          elsif actor.respond_to?(:maxsp)
            actor.sp = actor.maxsp if actor.sp < actor.maxsp
          end
        end
      end
    end

    if @state['oneHitKill'] && defined?($game_troop) && $game_troop
      enemies = $game_troop.respond_to?(:alive_members) ? $game_troop.alive_members : $game_troop.enemies
      enemies.each { |e| e.hp = 1 if e && e.hp > 1 }
    end

    if defined?($game_player) && $game_player
      $game_player.through = true if @state['noClip']
      if @state['noEncounters'] && $game_player.respond_to?(:make_encounter_count)
        $game_player.instance_variable_set(:@encounter_count, 99999)
      end
    end

    if @state['forceSaveMenu'] && defined?($game_system) && $game_system
      $game_system.save_disabled = false if $game_system.respond_to?(:save_disabled=)
      $game_system.menu_disabled = false if $game_system.respond_to?(:menu_disabled=)
    end

    if defined?($game_variables) && $game_variables
      @state['lockedVariables'].each do |k, v|
        id = k.to_i
        $game_variables[id] = v if $game_variables[id] != v
      end
    end
  rescue => _e
  end

  def self.handle_command(req)
    cmd = req['cmd'].to_s
    case cmd
    when 'setFlag'
      key = req['key'].to_s
      val = req['value']
      $game_player.through = false if key == 'noClip' && !val && defined?($game_player) && $game_player
      @state[key] = val
      { ok: true }
    when 'setSpeed'
      @state['gameSpeed'] = [[req['value'].to_f, 0.5].max, 4.0].min
      Graphics.frame_rate = (60 * @state['gameSpeed']).to_i if defined?(Graphics)
      { ok: true }
    when 'setGold'
      if defined?($game_party) && $game_party
        diff = req['amount'].to_i - $game_party.gold
        $game_party.gain_gold(diff)
      end
      { ok: true }
    when 'setSwitch'
      $game_switches[req['id'].to_i] = !!req['value'] if defined?($game_switches) && $game_switches
      { ok: true }
    when 'setVariable'
      id = req['id'].to_i
      val = req['value'].to_i
      $game_variables[id] = val if defined?($game_variables) && $game_variables
      if req['lock']
        @state['lockedVariables'][id.to_s] = val
      else
        @state['lockedVariables'].delete(id.to_s)
      end
      { ok: true }
    when 'teleport'
      if defined?($game_player) && $game_player && $game_player.respond_to?(:reserve_transfer)
        $game_player.reserve_transfer(req['mapId'].to_i, req['x'].to_i, req['y'].to_i)
      end
      { ok: true }
    when 'eval'
      begin
        res = eval(req['code'].to_s)
        { ok: true, output: res.inspect }
      rescue => e
        { ok: false, output: e.message }
      end
    when 'snapshot'
      build_snapshot
    else
      { ok: false, error: 'unknown command' }
    end
  end

  def self.build_snapshot
    ready = defined?($game_party) && !$game_party.nil? && defined?($data_system) && !$data_system.nil?
    return { ready: false, state: @state } unless ready

    members = $game_party.respond_to?(:members) ? $game_party.members : $game_party.actors
    actors = members.map do |a|
      {
        id: a.id,
        name: a.name.to_s,
        level: a.level,
        hp: a.hp,
        maxHp: a.respond_to?(:mhp) ? a.mhp : a.maxhp,
        mp: a.respond_to?(:mp) ? a.mp : a.sp,
        maxMp: a.respond_to?(:mmp) ? a.mmp : a.maxsp,
        atk: a.atk,
        def: a.respond_to?(:def) ? a.def : a.pdef,
        mat: a.respond_to?(:mat) ? a.mat : a.int,
        agi: a.agi
      }
    end

    switches = []
    if $data_system.switches
      (1...$data_system.switches.size).each do |i|
        break if switches.size >= 150
        name = $data_system.switches[i].to_s
        val = !!$game_switches[i]
        switches << { id: i, name: name.empty? ? "Switch ##{i}" : name, value: val } if !name.empty? || val
      end
    end

    variables = []
    if $data_system.variables
      (1...$data_system.variables.size).each do |i|
        break if variables.size >= 150
        name = $data_system.variables[i].to_s
        val = $game_variables[i]
        if !name.empty? || (val != 0 && !val.nil?)
          variables << {
            id: i,
            name: name.empty? ? "Var ##{i}" : name,
            value: val.to_s,
            locked: @state['lockedVariables'].key?(i.to_s)
          }
        end
      end
    end

    {
      ready: true,
      gold: $game_party.gold,
      mapId: defined?($game_map) && $game_map ? $game_map.map_id : 0,
      playerX: defined?($game_player) && $game_player ? $game_player.x : 0,
      playerY: defined?($game_player) && $game_player ? $game_player.y : 0,
      actors: actors,
      switches: switches,
      variables: variables,
      items: [],
      maps: [],
      state: @state
    }
  end
end

# Hook Graphics.update cleanly
if defined?(Graphics)
  class << Graphics
    alias rpgforge_orig_update update
    def update
      RPGForgeLive.start_ipc
      RPGForgeLive.poll_ipc
      RPGForgeLive.tick_cheats
      rpgforge_orig_update
    end
  end
end
