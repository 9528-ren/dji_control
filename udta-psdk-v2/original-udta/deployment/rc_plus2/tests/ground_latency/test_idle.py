"""Compile and exercise the exact receive loop with deterministic SDK responses."""
import subprocess,tempfile
from pathlib import Path

def test_receive():
    src=(Path(__file__).resolve().parents[4]/'output/ground_v10/B/burst.c').read_text()
    body=src[src.index('    uint8_t request[20];'):src.index('        uint32_t operation = read_u32(request + 4);')]
    test=r'''
#include <assert.h>
#include <stdint.h>
#include <inttypes.h>
#include <stdio.h>
#include <string.h>
#define DJI_ERROR_SYSTEM_MODULE_CODE_TIMEOUT 0xe1
#define MAGIC 0x55445441
typedef uint64_t T_DjiReturnCode;
static int exiting,peer,calls,accepted;
static uint32_t read_u32(const uint8_t *buf){unsigned val;memcpy(&val,buf,4);return val;}
static double now;
static double clock_ms(void){return now;}
struct input {uint64_t status;unsigned size;double ms;int stop;};
static struct input seq[4];
static uint64_t DjiMopChannel_RecvData(int p,uint8_t *data,unsigned n,uint32_t *received){
    assert(calls<4);
    struct input a=seq[calls++];
    now+=a.ms;exiting=a.stop;*received=a.size;
    if(a.size==20 && n==20){unsigned m=MAGIC;memcpy(data,&m,4);}
    return a.status;
}
static void serve(int control){
''' + body + r'''
        ++accepted;return;
    }
}
static void run(int channel, struct input first,struct input second,int count,int good){
    calls=accepted=exiting=0;
    seq[0]=first;seq[1]=second;serve(channel);
    assert(calls==count && accepted==good);
}
int main(void){
    struct input idle={0xe1,0,1800},full={0,20,5};
    run(1,idle,full,2,1);run(2,idle,full,2,1);
    run(0,idle,full,1,0);
    run(1,(struct input){0xf0000000bULL,0,1800},full,1,0);
    run(1,(struct input){0xe1,0,2},full,1,0);
    run(1,(struct input){0xe1,0,1800,1},full,1,0);
    run(1,(struct input){0,4,20},idle,2,0);
    run(1,(struct input){0xe1,4,1800},full,1,0);
    run(1,(struct input){0,0,1800},full,1,0);
}
'''
    with tempfile.TemporaryDirectory() as folder:
        exe=Path(folder)/'idle'
        subprocess.run(['cc','-std=c99','-x','c','-','-o',exe],input=test,text=True,check=True)
        subprocess.run([exe],check=True,timeout=3)
if __name__=='__main__':test_receive()
