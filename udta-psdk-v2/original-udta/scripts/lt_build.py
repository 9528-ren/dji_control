"""Generate a headless benchmark from upstream main.cpp, leaving checkout unchanged."""
from pathlib import Path
import shutil
import subprocess
import shlex

root=Path('third_party/YOLO_LT/inference_cpp')
work=Path('tmp/ltbench')
ort=(work/'onnxruntime-linux-x64-1.23.2').resolve()
s=(root/'main.cpp').read_text()
def swap(a,b):
    global s
    assert s.count(a)==1,a
    s=s.replace(a,b)
def section(a,b,new):
    swap(s[s.index(a):s.index(b,s.index(a))],new)
s='#include <fstream>\n'+s
swap('int main(int argc, char** argv) {','int main(int argc, char** argv) {\n    cv::setNumThreads(1);')
swap('std::string model_dir = (project_dir / "model").string();','std::string model_dir = fs::path(model_path).parent_path().string();')
section('    cv::VideoCapture cap','    // ==================== State', '''
    std::ifstream input(video_path);
    std::ofstream report(argv[3]);
    std::string line;
    const std::string mode=argv[4];
    const bool seeded=mode=="seed";
    cv::Mat prevFrame;
    if(seeded || mode=="auto"){
        if(!getline(input,line))return 2;
        prevFrame=cv::imread(line);
        if(prevFrame.empty())return 3;
    }
    if(seeded){
        cv::Rect seed(atoi(argv[5]),atoi(argv[6]),atoi(argv[7]),atoi(argv[8]));
        if(!initTracker(*tracker,prevFrame,seed))return 4;
    }
''')
swap('bool tracking_state = false;', 'bool tracking_state = seeded;')
swap('while (cap.read(currentFrame)) {','while (getline(input,line)) {\n        currentFrame=cv::imread(line);')
swap('if (currentFrame.empty()) break;', 'if (currentFrame.empty()) return 5;')
swap('frame_count++;','''frame_count++;
        auto logbox = [&](const cv::Rect &r, std::string stage){
            auto now=std::chrono::high_resolution_clock::now();
            report<<frame_count<<" "<<stage<<" "<<r.x<<" "<<r.y<<" "<<r.br().x<<" "<<r.br().y<<" "<<std::chrono::duration<double,std::milli>(now-t_start).count()<<std::endl;
        };
        if(mode=="detect"){
            float best=CONF_THRESH; cv::Rect box;
            for(auto &d:yolo.detect(currentFrame,CONF_THRESH,NMS_THRESH)){
                if(d.conf>best){best=d.conf;box=yolo.get_rect(currentFrame,d.bbox);}
            }
            logbox(box,"detect");continue;
        }
        cv::Rect answer;
        std::string stage="track";''')
swap('tracking_state = true;', 'tracking_state = true; answer=detected_bbox;')
swap('// State transition: init tracker','stage=search_mode;')
swap('tracking_state = false;\n                continue;', 'tracking_state = false; logbox({},"outside");\n                continue;')
swap('cv::rectangle(displayFrame, rect,','answer=rect; cv::rectangle(displayFrame, rect,')
section('        auto t_end =','    std::cout << "Process finished.', '''        logbox(answer,stage);
    }
''')
(work/'main.cpp').write_text(s)
cmd=['g++','-std=c++17','-O2','-I'+str(root/'include'),'-I'+str(ort/'include'),str(work/'main.cpp'),*map(str,(root/'src').glob('*.cpp')),'-L'+str(ort/'lib'),'-Wl,-rpath,'+str(ort/'lib'),'-lonnxruntime',*shlex.split(subprocess.check_output(['pkg-config','--cflags','--libs','opencv4'],text=True)),'-o',str(work/'replay')]
subprocess.run(cmd,check=True)
