import os
from pathlib import Path
import runpy
from unittest.mock import patch

program = Path(__file__).resolve().parent.parent / 'connect.py'
with patch('getpass.getpass', return_value='local' * 8),patch('builtins.input', return_value='y'),patch('subprocess.run') as run:
    runpy.run_path(str(program), run_name="__main__")
    assert len(run.call_args_list)==4
    assert run.call_args_list[0].args[0][2]=='--no-rebind'
    assert run.call_args_list[-1].args[0][2]=='--remove'
    assert run.call_args_list[1].args[0][-1]=='doctor'
    assert run.call_args_list[2].args[0][-3:]==['demo','--space','2']
    assert run.call_args_list[2].kwargs['env']['ORBIT_TOKEN'] == 'local' * 8
print('Temporary USB connection flow OK')
