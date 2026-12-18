"""Compile the actual upstream NetBridge and test Python transport on loopback.

Only NetBridge runs. Its command handler is a protocol fixture, not a DJI flight
controller. No PSDK, camera, aircraft or external network endpoint is used.
"""
import argparse
import os
from pathlib import Path
import socket
import subprocess
import sys
import tempfile
import time

from skill import RuntimeSkills, TrackClient

HARNESS = r'''
#include "NetBridge.h"
#include <iostream>
#include <string>
namespace maicro {
thread_local NetBridge *tl_netRoute = nullptr;
thread_local uint64_t tl_netRouteGen = 0;
}
int main(int argc, char **argv) {
  maicro::NetBridge bridge;
  int rc=bridge.Start(std::stoi(argv[1]), [&](const std::string &line) {
    auto a=line.find(','); auto b=line.find(',',a+1);
    auto rid=line.substr(a+1,b-a-1); auto body=line.substr(b+1);
    std::string out="TRK,"+rid+",OK";
    if(body=="FOLLOW_STAT") out+=",123,1,1,1,7,,5";
    else if(body=="FOLLOW_DETECT") {
      out+=",QUEUED";
      bridge.SendToDispatcher("VDET,123,1,0,1920,1080,1,7,0,5000,5000,2000,3500,90\n");
    } else if(body=="FOLLOW_START,123,7,0.5,0.35") out+=",QUEUED,7";
    else if(body=="FOLLOW_RECON,135,0.5,0.35"||body=="FOLLOW_STOP"||body=="FOLLOW_DETECT_STOP") out+=",QUEUED";
    else if(body=="FOLLOW_PING") {}
    else if(body.find("VOICE,")==0) {
      auto c=body.find(',',6);
      auto tail=body.substr(c+1); auto role=tail.find(',');
      auto request=tail.substr(0,role);
      out+=",VOICE1,PREPARING,"+request+",-";
    } else out="TRK,"+rid+",ERROR:fixture_unexpected_command";
    bridge.SendToDispatcher(out+"\n");
  });
  if(rc) return rc;
  std::cout<<"READY"<<std::endl;
  std::cin.get(); bridge.Stop();
}
'''


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('upstream', type=Path)
    args = parser.parse_args()
    source = args.upstream / 'module/mop/NetBridge.cc'
    if not source.is_file():
        parser.error('upstream must contain module/mop/NetBridge.cc')
    with tempfile.TemporaryDirectory(prefix='skill-netbridge-') as directory:
        root = Path(directory)
        (root / 'MaicroLogger.inl').write_text('#define MAICRO_WARN(...)\n#define MAICRO_INFO(...)\n#define MAICRO_ERROR(...)\n')
        (root / 'probe.cc').write_text(HARNESS)
        command = [os.environ.get('CXX', 'c++'), '-std=c++14', '-pthread', '-I' + str(root),
                   '-I' + str(source.parent), str(source), str(root / 'probe.cc'), '-o', str(root / 'probe')]
        if sys.platform == 'darwin':
            command.insert(1, '-DMSG_NOSIGNAL=0')
        else:
            command.append('-ldl')
        subprocess.run(command, check=True)
        with socket.socket() as reservation:
            reservation.bind(('127.0.0.1', 0))
            port = reservation.getsockname()[1]
        process = subprocess.Popen([str(root / 'probe'), str(port)], stdin=subprocess.PIPE,
                                   stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
        client = None
        try:
            if process.stdout.readline().strip() != 'READY':
                raise RuntimeError('NetBridge fixture did not start')
            client = TrackClient.connect(f'ws://127.0.0.1:{port}')
            runtime = RuntimeSkills(client)
            runtime.execute({'skill': 'person_detect', 'args': {}}, session_id='probe')
            deadline = time.monotonic() + 1
            while client.snapshot() is None and time.monotonic() < deadline:
                time.sleep(.01)
            follow = runtime.execute({'skill': 'person_follow', 'args': {}}, session_id='probe')
            assert follow['target_id'] == 7 and not follow['completed']
            assert runtime.heartbeat('probe', follow['lease_id']) == {'renewed': True}
            runtime.execute({'skill': 'directional_recon', 'args': {'heading_deg': 135}}, session_id='probe')
            runtime.execute({'skill': 'visual_stop', 'args': {}}, session_id='probe')
            from skill.preset_catalog import COMMANDS
            for name in COMMANDS:
                args = {'role': 1} if name == 'flight_depart' else {}
                result = runtime.execute({'skill': name, 'args': args}, session_id='probe')
                assert result['accepted'] and result['stage'] == 'PREPARING'
            print('PASS: upstream NetBridge WebSocket; four visual skills, heartbeat and seven preset commands.')
        finally:
            if client:
                client.close()
            process.communicate('\n', timeout=5)
            if process.returncode:
                raise RuntimeError('NetBridge fixture exited with failure')


if __name__ == '__main__':
    main()
